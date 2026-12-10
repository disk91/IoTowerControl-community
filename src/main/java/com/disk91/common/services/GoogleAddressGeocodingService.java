/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
 *
 *    Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 *    and associated documentation files (the "Software"), to deal in the Software without restriction,
 *    including without limitation the rights to use, copy, modify, merge, publish, distribute,
 *    sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
 *    furnished to do so, subject to the following conditions:
 *
 *    The above copyright notice and this permission notice shall be included in all copies or
 *    substantial portions of the Software.
 *
 *    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 *    FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS
 *    OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 *    WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 *    IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.disk91.common.services;

import com.disk91.common.api.interfaces.AddressGeocodingBody;
import com.disk91.common.api.interfaces.AddressGeocodingResponseItf;
import com.disk91.common.api.interfaces.AddressGeocodingResultItf;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.tools.GeolocationTools;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITHackerException;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITOverQuotaException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITTooManyException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Resolve a postal address into coordinates with the Google Geocoding API. The results are never cached (the address
 * is a user input, possibly personal, and the Google terms restrict the storage). As each call is billed, the calls
 * are limited per user and for the whole instance (sliding window of one minute).
 * The API key is common.google.api.key (same as the Wi-Fi geolocation service), it is never logged.
 */
@Service
public class GoogleAddressGeocodingService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected CommonConfig commonConfig;

    protected static final String GEOCODING_URL = "https://maps.googleapis.com/maps/api/geocode/json";
    protected static final int ADDRESS_MAX_LENGTH = 256;
    protected static final long RATE_WINDOW_MS = 60_000;
    protected static final int ROOFTOP_ACCURACY_M = 10;
    protected static final int ACCURACY_MAX_M = 1_000_000;
    protected static final Pattern LANGUAGE_PATTERN = Pattern.compile("^[a-z]{2}(-[A-Za-z]{2,4})?$");
    protected static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}]");
    protected static final Pattern SUSPICIOUS_PATTERN = Pattern.compile(
            "(?i)(<\\s*/?\\s*(script|iframe|object|embed|svg|img|link|style)\\b"
                    + "|javascript\\s*:"
                    + "|\\bon(load|error|click|mouseover|focus|blur)\\s*="
                    + "|\\{\\s*\"?\\$[a-z]+)"
    );

    // Sliding windows of the call dates, per requester and global
    protected final Map<String, ArrayDeque<Long>> userCalls = new ConcurrentHashMap<>();
    protected final ArrayDeque<Long> globalCalls = new ArrayDeque<>();

    protected final ObjectMapper mapper = new ObjectMapper();

    /**
     * Result of the Google API parsing
     * @param status - Google status (OK, ZERO_RESULTS, OVER_QUERY_LIMIT, REQUEST_DENIED, INVALID_REQUEST, UNKNOWN_ERROR)
     * @param results - candidates, empty when none
     */
    public record GeocodingResult(String status, ArrayList<AddressGeocodingResultItf> results) {}

    /**
     * Resolve an address into a list of candidate positions, the best first
     * @param requester - login of the requester (rate limit)
     * @param body - address and optional language
     * @param req - request for IP tracing
     * @return the candidates, empty list when the address is not found
     * @throws ITParseException - when the address or the language is invalid, or the geocoding service fails
     * @throws ITHackerException - when an injection attempt is detected
     * @throws ITTooManyException - when the requester or the instance reached the rate limit
     * @throws ITNotFoundException - when the geocoding is not configured (no Google API key)
     * @throws ITOverQuotaException - when the Google quota is reached
     */
    public AddressGeocodingResponseItf geocodeAddress(
            String requester,
            AddressGeocodingBody body,
            HttpServletRequest req
    ) throws ITParseException, ITHackerException, ITTooManyException, ITNotFoundException, ITOverQuotaException {

        // Input verification
        if ( body == null || body.getAddress() == null || body.getAddress().isBlank() ) throw new ITParseException("common-geoc-address-required");
        String address = body.getAddress().trim().replaceAll("\\s+", " ");
        if ( SUSPICIOUS_PATTERN.matcher(address).find() ) {
            log.warn("[common] Suspicious address in geocoding request from {}", requester);
            throw new ITHackerException("common-geoc-suspicious-input");
        }
        if ( address.length() > ADDRESS_MAX_LENGTH || CONTROL_CHARS.matcher(address).find() ) throw new ITParseException("common-geoc-address-invalid");
        String language = ( body.getLanguage() != null ) ? body.getLanguage().trim() : "";
        if ( !language.isEmpty() && !LANGUAGE_PATTERN.matcher(language).matches() ) throw new ITParseException("common-geoc-language-invalid");

        String key = commonConfig.getGoogleApiKey();
        if ( key == null || key.isEmpty() ) throw new ITNotFoundException("common-geoc-disabled");
        checkRate(requester);

        // Call, never cached
        String json;
        try {
            json = callGeocodingApi(address, language, key);
        } catch (HttpStatusCodeException x) {
            log.error("[common] Geocoding API returned the HTTP status {}", x.getStatusCode().value());
            throw new ITParseException("common-geoc-failed");
        } catch (Exception x) {
            // The exception message may contain the URL with the API key, never log it
            log.error("[common] Geocoding API call failed ({})", x.getClass().getSimpleName());
            throw new ITParseException("common-geoc-failed");
        }

        GeocodingResult r = parseResponse(json, commonConfig.getGeocodingResultsMax());
        switch ( r.status() ) {
            case "OK", "ZERO_RESULTS" -> {
                log.debug("[common] Geocoding request from {} returned {} result(s)", requester, r.results().size());
                AddressGeocodingResponseItf resp = new AddressGeocodingResponseItf();
                resp.setResults(r.results());
                return resp;
            }
            case "OVER_QUERY_LIMIT", "OVER_DAILY_LIMIT" -> {
                log.error("[common] Geocoding API quota reached");
                throw new ITOverQuotaException("common-geoc-over-quota");
            }
            default -> {
                // REQUEST_DENIED (key or API not enabled), INVALID_REQUEST, UNKNOWN_ERROR
                log.error("[common] Geocoding API refused the request with status {}", r.status());
                throw new ITParseException("common-geoc-failed");
            }
        }
    }

    /**
     * Verify and record a call in the user and global sliding windows
     * @param requester - login of the requester
     * @throws ITTooManyException - when one of the limits is reached, the call is not recorded
     */
    protected void checkRate(String requester) throws ITTooManyException {
        long now = Now.NowUtcMs();
        synchronized (globalCalls) {
            purge(globalCalls, now);
            if ( globalCalls.size() >= commonConfig.getGeocodingGlobalRatePerMinute() ) {
                log.warn("[common] Geocoding global rate limit reached");
                throw new ITTooManyException("common-geoc-busy");
            }
            ArrayDeque<Long> calls = userCalls.computeIfAbsent(requester, k -> new ArrayDeque<>());
            synchronized (calls) {
                purge(calls, now);
                if ( calls.size() >= commonConfig.getGeocodingUserRatePerMinute() ) {
                    log.warn("[common] Geocoding rate limit reached by {}", requester);
                    throw new ITTooManyException("common-geoc-too-many");
                }
                calls.addLast(now);
            }
            globalCalls.addLast(now);
            // Forget the inactive users, the map stays small
            if ( userCalls.size() > 1000 ) {
                userCalls.entrySet().removeIf(e -> {
                    synchronized (e.getValue()) {
                        purge(e.getValue(), now);
                        return e.getValue().isEmpty();
                    }
                });
            }
        }
    }

    private static void purge(ArrayDeque<Long> calls, long now) {
        while ( !calls.isEmpty() && calls.peekFirst() < now - RATE_WINDOW_MS ) calls.pollFirst();
    }

    /**
     * Call the Google Geocoding API
     * @param address - normalized address
     * @param language - language, empty for the default
     * @param key - Google API key
     * @return the JSON response
     */
    protected String callGeocodingApi(String address, String language, String key) {
        UriComponentsBuilder b = UriComponentsBuilder.fromUriString(GEOCODING_URL)
                .queryParam("address", "{address}")
                .queryParam("key", "{key}");
        if ( !language.isEmpty() ) b.queryParam("language", "{language}");
        // Variables are strictly encoded (&, +, = in the address)
        URI uri = ( language.isEmpty() )
                ? b.encode().buildAndExpand(address, key).toUri()
                : b.encode().buildAndExpand(address, key, language).toUri();

        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(commonConfig.getGeocodingTimeoutMs());
        f.setReadTimeout(commonConfig.getGeocodingTimeoutMs());
        RestTemplate restTemplate = new RestTemplate(f);
        return restTemplate.getForObject(uri, String.class);
    }

    /**
     * Parse the Google Geocoding API response
     * @param json - response body
     * @param max - max number of candidates kept
     * @return the status and the candidates
     */
    public GeocodingResult parseResponse(String json, int max) {
        ArrayList<AddressGeocodingResultItf> list = new ArrayList<>();
        if ( json == null || json.isEmpty() ) return new GeocodingResult("UNKNOWN_ERROR", list);
        try {
            JsonNode root = mapper.readTree(json);
            String status = root.path("status").asText("UNKNOWN_ERROR");
            for ( JsonNode n : root.path("results") ) {
                if ( list.size() >= max ) break;
                JsonNode geometry = n.path("geometry");
                JsonNode loc = geometry.path("location");
                if ( !loc.has("lat") || !loc.has("lng") ) continue;
                double lat = loc.path("lat").asDouble();
                double lng = loc.path("lng").asDouble();
                if ( lat < -90 || lat > 90 || lng < -180 || lng > 180 ) continue;
                String type = geometry.path("location_type").asText("APPROXIMATE");

                AddressGeocodingResultItf r = new AddressGeocodingResultItf();
                r.setFormattedAddress(n.path("formatted_address").asText(""));
                r.setLatitude(lat);
                r.setLongitude(lng);
                r.setLocationType(type);
                r.setPlaceId(n.path("place_id").asText(""));
                r.setAccuracy(estimateAccuracy(type, geometry.path("viewport")));
                list.add(r);
            }
            return new GeocodingResult(status, list);
        } catch (Exception x) {
            log.error("[common] Unable to parse the geocoding response ({})", x.getClass().getSimpleName());
            return new GeocodingResult("UNKNOWN_ERROR", new ArrayList<>());
        }
    }

    /**
     * Estimate the accuracy of a result: an exact address is about 10 m, otherwise half of the diagonal of the area
     * @param type - Google location type
     * @param viewport - Google viewport (northeast / southwest), can be missing
     * @return the accuracy in meters
     */
    protected static int estimateAccuracy(String type, JsonNode viewport) {
        if ( "ROOFTOP".equals(type) ) return ROOFTOP_ACCURACY_M;
        JsonNode ne = viewport.path("northeast");
        JsonNode sw = viewport.path("southwest");
        if ( !ne.has("lat") || !sw.has("lat") ) return "RANGE_INTERPOLATED".equals(type) ? 50 : 1000;
        double d = GeolocationTools.distanceBetween(
                ne.path("lat").asDouble(), sw.path("lat").asDouble(),
                ne.path("lng").asDouble(), sw.path("lng").asDouble(),
                0.0, 0.0
        ) / 2.0;
        return (int) Math.min(ACCURACY_MAX_M, Math.max(ROOFTOP_ACCURACY_M, Math.round(d)));
    }
}
