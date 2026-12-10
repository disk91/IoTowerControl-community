# Common Service & Tools catalog

## Tools

### GeolocationTools
Provides tools to solve geolocation problems.
- `isAValidCoordinate` - check if a coordinate is valid
- `distanceBetween` - calculate the distance between two coordinates


## WiFiMacGeolocationService
Provides a Wi-Fi mac geolocation caching and positioning service based on Location recorded by user to map its facilities
Service is associated to configuration entries in `common.properties` file:
- `common.wifimac.cache.size` : Number of element to keep in cache, overridable by environment variable `COMMON_WIFIMAC_CACHE_SIZE`, 0 deactivate cache use
- `common.wifimac.cache.ttl` : Time to live of cache element in **seconds** in cache, overridable by environment variable `COMMON_WIFIMAC_CACHE_TTL`
- `common.wifimac.cache.logperiod` : Period of cache log in **milliseconds**, when >=24h the log is disabled, overridable by environment variable `COMMON_WIFIMAC_CACHE_LOGPERIOD`

Service propose to record locations, they can be manually set with a `CERIFIED` coordinate, so they will be unchanged over
time. `attenuation` allows to have a per hotspot radio model. It's also possible to report new location over time like from a GPS tracker or an external resolution
system. In this case, the status is `VALID`and the position will be updated over time when a better `rssi` is provided.
In case the same **mac** address is reported from different and incompatible locations, the mac address becomes `INVALIDATED` and will not ever been used and updated.

### API
- `getWiFiMacLocation` - search if a mac-address exists in the database / cache and return it
- `upsertWiFiMacLocation` - insert or update a mac-address location in the database / cache
- `getGeoLocation` - return the geolocation of a mac-address based on the database / cache ; associate macs and update location in the meantime



## GoogleWiFiGeolocationService
Based on the Google geolocation API, if provides a position based on the Wi-Fi mac addresses provided.

Service is associated to configuration entries in `common.properties` file:
- `common.google.api.key`: the Google API key, overridable by environment variable `COMMON_GOOGLE_API_KEY`

## GoogleAddressGeocodingService
Resolves a postal address into candidate positions with the Google Geocoding API
(`https://maps.googleapis.com/maps/api/geocode/json`). It uses the same Google API key as the Wi-Fi geolocation
service (the Geocoding API must be enabled on the key).

- **No cache**: the resolutions are never cached nor stored (user input, possibly personal, and Google terms).
- **Rate limits** (each call is billed): per user and for the whole instance, on a sliding window of one minute; a
  refused call is not sent to Google (`common-geoc-too-many`, `common-geoc-busy`, HTTP 429).
- The address is normalized (trimmed, spaces collapsed), limited to 256 characters, checked against injections, and
  strictly URL-encoded. The API key and the addresses are never logged (addresses only at debug level, exception
  messages possibly containing the URL are never logged).
- Each candidate gives the formatted address, the coordinates, the Google `location_type` and an estimated accuracy:
  10 m for `ROOFTOP`, otherwise half of the diagonal of the result viewport.
- Google errors: `OVER_QUERY_LIMIT` → `common-geoc-over-quota` (HTTP 425), `REQUEST_DENIED` / `INVALID_REQUEST` /
  `UNKNOWN_ERROR` / HTTP or network failure → `common-geoc-failed` (HTTP 400, logged as error). Without API key the
  service answers `common-geoc-disabled` (HTTP 404).

Service is associated to configuration entries in `common.properties` file:
- `common.google.api.key`: the Google API key, overridable by environment variable `COMMON_GOOGLE_API_KEY`
- `common.geocoding.user.rate.per.minute`: max calls per user and per minute (default 20), `COMMON_GEOCODING_USER_RATE_PER_MINUTE`
- `common.geocoding.global.rate.per.minute`: max calls per minute for the instance (default 300), `COMMON_GEOCODING_GLOBAL_RATE_PER_MINUTE`
- `common.geocoding.results.max`: max candidates returned (default 5), `COMMON_GEOCODING_RESULTS_MAX`
- `common.geocoding.timeout.ms`: timeout of the Google call (default 5000), `COMMON_GEOCODING_TIMEOUT_MS`

### API
`POST /common/1.0/geocoding/address` (complete login required)

```json
{ "address": "10 rue de Rivoli, Paris", "language": "fr" }
```

```json
{
  "results": [
    { "formattedAddress": "10 Rue de Rivoli, 75004 Paris, France", "latitude": 48.8556, "longitude": 2.3580,
      "accuracy": 10, "locationType": "ROOFTOP", "placeId": "ChIJ..." }
  ]
}
```

An address not found returns an empty `results` list (HTTP 200).

## ChirpstackIntegrationService
Provides integration with Chirpstack LoRaWAN network server.
