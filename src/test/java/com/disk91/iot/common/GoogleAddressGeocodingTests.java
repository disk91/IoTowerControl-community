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
package com.disk91.iot.common;

import com.disk91.common.api.interfaces.AddressGeocodingBody;
import com.disk91.common.api.interfaces.AddressGeocodingResponseItf;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.services.GoogleAddressGeocodingService;
import com.disk91.common.tools.exceptions.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class GoogleAddressGeocodingTests {

    private static final String OK_RESPONSE = """
            {
              "status": "OK",
              "results": [
                { "formatted_address": "10 Rue de Rivoli, 75004 Paris, France", "place_id": "P1",
                  "geometry": { "location": { "lat": 48.8556, "lng": 2.3580 }, "location_type": "ROOFTOP",
                                "viewport": { "northeast": { "lat": 48.857, "lng": 2.359 }, "southwest": { "lat": 48.854, "lng": 2.356 } } } },
                { "formatted_address": "Paris, France", "place_id": "P2",
                  "geometry": { "location": { "lat": 48.8566, "lng": 2.3522 }, "location_type": "APPROXIMATE",
                                "viewport": { "northeast": { "lat": 48.9021, "lng": 2.4699 }, "southwest": { "lat": 48.8155, "lng": 2.2241 } } } },
                { "formatted_address": "Broken", "geometry": { "location": { "lat": 120, "lng": 2 } } }
              ]
            }
            """;

    // Service with the Google call replaced, records the calls
    static class TestService extends GoogleAddressGeocodingService {
        String response = OK_RESPONSE;
        final List<String> addresses = new ArrayList<>();
        TestService(CommonConfig c) { this.commonConfig = c; }
        @Override
        protected String callGeocodingApi(String address, String language, String key) {
            addresses.add(address);
            return response;
        }
    }

    private CommonConfig config;
    private TestService service;

    @BeforeEach
    public void setup() {
        config = mock(CommonConfig.class);
        when(config.getGoogleApiKey()).thenReturn("test-key");
        when(config.getGeocodingUserRatePerMinute()).thenReturn(3);
        when(config.getGeocodingGlobalRatePerMinute()).thenReturn(5);
        when(config.getGeocodingResultsMax()).thenReturn(5);
        when(config.getGeocodingTimeoutMs()).thenReturn(1000);
        service = new TestService(config);
    }

    private static AddressGeocodingBody body(String address, String language) {
        AddressGeocodingBody b = new AddressGeocodingBody();
        b.setAddress(address);
        b.setLanguage(language);
        return b;
    }

    private static void assertSlug(Class<? extends Exception> c, String slug, org.junit.jupiter.api.function.Executable e) {
        Exception x = assertThrows(c, e);
        assertEquals(slug, x.getMessage());
    }

    @Test
    public void testParseResponse() {
        GoogleAddressGeocodingService.GeocodingResult r = service.parseResponse(OK_RESPONSE, 5);
        assertEquals("OK", r.status());
        assertEquals(2, r.results().size(), "invalid coordinates skipped");
        assertEquals("10 Rue de Rivoli, 75004 Paris, France", r.results().get(0).getFormattedAddress());
        assertEquals(48.8556, r.results().get(0).getLatitude(), 1e-9);
        assertEquals(10, r.results().get(0).getAccuracy(), "rooftop accuracy");
        assertEquals("ROOFTOP", r.results().get(0).getLocationType());
        assertEquals("P1", r.results().get(0).getPlaceId());
        int cityAccuracy = r.results().get(1).getAccuracy();
        assertTrue(cityAccuracy > 5000 && cityAccuracy < 15000, "approximate accuracy from the viewport: " + cityAccuracy);
        assertEquals(1, service.parseResponse(OK_RESPONSE, 1).results().size(), "max results");
        assertEquals("UNKNOWN_ERROR", service.parseResponse("not json", 5).status());
        assertEquals("UNKNOWN_ERROR", service.parseResponse(null, 5).status());
    }

    @Test
    public void testGeocodeAddress() throws Exception {
        AddressGeocodingResponseItf r = service.geocodeAddress("u", body("  10   rue de Rivoli\nParis ", "fr"), null);
        assertEquals(2, r.getResults().size());
        assertEquals("10 rue de Rivoli Paris", service.addresses.getFirst(), "address normalized");

        service.response = "{\"status\":\"ZERO_RESULTS\",\"results\":[]}";
        assertTrue(service.geocodeAddress("u2", body("nowhere", null), null).getResults().isEmpty(), "not found is an empty list");
    }

    @Test
    public void testGoogleErrors() {
        service.response = "{\"status\":\"OVER_QUERY_LIMIT\",\"results\":[]}";
        assertSlug(ITOverQuotaException.class, "common-geoc-over-quota", () -> service.geocodeAddress("a", body("Paris", null), null));
        service.response = "{\"status\":\"REQUEST_DENIED\",\"results\":[]}";
        assertSlug(ITParseException.class, "common-geoc-failed", () -> service.geocodeAddress("b", body("Paris", null), null));
        service.response = "garbage";
        assertSlug(ITParseException.class, "common-geoc-failed", () -> service.geocodeAddress("c", body("Paris", null), null));
    }

    @Test
    public void testInputValidation() {
        assertSlug(ITParseException.class, "common-geoc-address-required", () -> service.geocodeAddress("u", body("  ", null), null));
        assertSlug(ITParseException.class, "common-geoc-address-required", () -> service.geocodeAddress("u", null, null));
        assertSlug(ITParseException.class, "common-geoc-address-invalid", () -> service.geocodeAddress("u", body("a".repeat(257), null), null));
        assertSlug(ITParseException.class, "common-geoc-language-invalid", () -> service.geocodeAddress("u", body("Paris", "french;drop"), null));
        assertSlug(ITHackerException.class, "common-geoc-suspicious-input", () -> service.geocodeAddress("u", body("<script>alert(1)</script>", null), null));
        assertSlug(ITHackerException.class, "common-geoc-suspicious-input", () -> service.geocodeAddress("u", body("{\"$ne\": 1}", null), null));
        assertTrue(service.addresses.isEmpty(), "invalid inputs never sent to Google");
    }

    @Test
    public void testDisabledWithoutKey() {
        when(config.getGoogleApiKey()).thenReturn("");
        assertSlug(ITNotFoundException.class, "common-geoc-disabled", () -> service.geocodeAddress("u", body("Paris", null), null));
    }

    @Test
    public void testRateLimits() throws Exception {
        for ( int i = 0 ; i < 3 ; i++ ) service.geocodeAddress("user-a", body("Paris", null), null);
        assertSlug(ITTooManyException.class, "common-geoc-too-many", () -> service.geocodeAddress("user-a", body("Paris", null), null));
        // Another user is not limited by the first one, until the global limit
        service.geocodeAddress("user-b", body("Paris", null), null);
        service.geocodeAddress("user-b", body("Paris", null), null);
        assertSlug(ITTooManyException.class, "common-geoc-busy", () -> service.geocodeAddress("user-c", body("Paris", null), null));
        assertEquals(5, service.addresses.size(), "refused calls not sent");
    }

    @Test
    public void testAddressStrictlyEncoded() {
        // Same encoding as the service: the reserved characters of the address can't inject parameters
        String uri = UriComponentsBuilder.fromUriString("https://maps.googleapis.com/maps/api/geocode/json")
                .queryParam("address", "{address}").queryParam("key", "{key}")
                .encode().buildAndExpand("1 rue A&B+C=D", "k").toUri().toString();
        assertTrue(uri.contains("address=1%20rue%20A%26B%2BC%3DD&key=k"), uri);
    }
}
