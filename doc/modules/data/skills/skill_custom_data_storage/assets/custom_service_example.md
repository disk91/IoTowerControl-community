## Complete example: dew point computed from each frame

Java 21 / Spring Boot 3.5, project conventions: English comments, `[module]` log prefix, `IT*` exceptions with short
slugs. The service computes the dew point of a device from its temperature and humidity each time a frame is
received, stores it, and offers a function to read the last dew points.

The device family has the fields `temperature` (double, `avg_min_max`) and `humidity` (integer, `avg_min_max`), and a
field `dewPoint` (double, celsius, `avg_min_max`) so the front-end displays it with the other measures.

```java
package com.disk91.custom.services;

import com.disk91.capture.drivers.standard.DefaultProcessorForPivot;
import com.disk91.capture.interfaces.CaptureDataPivot;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.interfaces.DataStorePoint;
import com.disk91.data.interfaces.DataStoreValue;
import com.disk91.data.services.DataStoreService;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.services.DeviceCache;
import com.disk91.devices.services.DeviceFamilyCache;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Dew point computation: after the decoded data processor (pivot chain id "0"), compute the dew point of the device
 * from the temperature and the humidity stored for the frame, and store it in the field dewPoint of the device family.
 */
@Service
public class DewPointService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Runs after the decoded data processor "0" (ascending string order)
    public static final String PROCESSOR_ID = "1";

    protected static final String FIELD_TEMPERATURE = "temperature";
    protected static final String FIELD_HUMIDITY = "humidity";
    protected static final String FIELD_DEW_POINT = "dewPoint";

    // The temperature and humidity of the frame are at most this old (ms)
    protected static final long MAX_AGE_MS = 60_000L;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @PostConstruct
    void init() {
        DefaultProcessorForPivot.addProcessor(PROCESSOR_ID, this::process);
    }

    @PreDestroy
    void stop() {
        DefaultProcessorForPivot.removeProcessor(PROCESSOR_ID);
    }

    /**
     * Pivot chain entry: compute and store the dew point of the device of the frame, errors are logged, never thrown
     * @param pivot - received pivot, its decoded values are already stored by the decoded data processor
     */
    public void process(CaptureDataPivot pivot) {
        if ( pivot == null || pivot.getMetadata() == null || pivot.getMetadata().getDeviceId() == null ) return;
        try {
            computeDewPoint(pivot.getMetadata().getDeviceId());
        } catch (ITNotFoundException x) {
            // Device without family, family without dewPoint field, or no temperature / humidity: nothing to compute
            log.debug("[custom] No dew point for device {} ({})", pivot.getMetadata().getDeviceId(), x.getMessage());
        } catch (ITParseException x) {
            log.warn("[custom] Dew point of device {} not stored ({})", pivot.getMetadata().getDeviceId(), x.getMessage());
        }
    }

    /**
     * Compute the dew point from the latest temperature and humidity of a device and store it at their time
     * @param deviceId - device id
     * @return the dew point stored (celsius)
     * @throws ITNotFoundException - device, family, field or values not found
     * @throws ITParseException - the value can't be stored
     */
    public double computeDewPoint(String deviceId) throws ITNotFoundException, ITParseException {
        Device device = deviceCache.getDevice(deviceId);
        if ( device.getFamilyId() == null ) throw new ITNotFoundException("custom-dew-point-no-family");
        DeviceFamily family = deviceFamilyCache.getFamily(device.getFamilyId());
        DevFamilyField dewField = findField(family, FIELD_DEW_POINT);

        // Latest values, the aggregation is known: one collection read each
        DataStoreValue t = dataStoreService.getLast(device, FIELD_TEMPERATURE, DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX);
        DataStoreValue h = dataStoreService.getLast(device, FIELD_HUMIDITY, DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.AVG_MIN_MAX);

        // Both values must come from the same frame (same time)
        if ( t.getTimeMs() != h.getTimeMs() ) throw new ITNotFoundException("custom-dew-point-no-pair");
        double temperature = ((Number) t.getValue()).doubleValue();
        double humidity = ((Number) h.getValue()).doubleValue();
        if ( humidity <= 0 || humidity > 100 ) throw new ITParseException("custom-dew-point-invalid-input");

        // Magnus formula
        double a = 17.62, b = 243.12;
        double gamma = Math.log(humidity / 100.0) + (a * temperature) / (b + temperature);
        double dewPoint = Math.round((b * gamma) / (a - gamma) * 100.0) / 100.0;

        // Described by the family field: type, aggregation, encryption of the field
        dataStoreService.store(device, DataStorePoint.fromField(dewField, dewPoint).at(t.getTimeMs()));
        return dewPoint;
    }

    /**
     * Get the last dew points of a device, the most recent first
     * @param deviceId - device id
     * @param n - number of values
     * @return the values
     * @throws ITNotFoundException - device not found
     * @throws ITParseException - invalid count
     */
    public List<DataStoreValue> getLastDewPoints(String deviceId, int n) throws ITNotFoundException, ITParseException {
        Device device = deviceCache.getDevice(deviceId);
        return dataStoreService.getLastN(device, FIELD_DEW_POINT, DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, n);
    }

    /**
     * Find a field of the device family data structure
     * @param family - device family
     * @param name - field name
     * @return the field
     * @throws ITNotFoundException - the family has no such field
     */
    protected DevFamilyField findField(DeviceFamily family, String name) throws ITNotFoundException {
        if ( family.getDataStruct() != null ) {
            for ( DevFamilyField f : family.getDataStruct() ) {
                if ( f != null && name.equals(f.getName()) ) return f;
            }
        }
        throw new ITNotFoundException("custom-dew-point-no-field");
    }
}
```

## Variant: data imported from another source

Values received from an external system for a device, several fields at the same time, described by the caller (the
fields are not in the family: stored and readable by the custom services, not displayed by the front-end):

```java
/**
 * Store the weather of the device location received from an external service
 * @param deviceId - device id
 * @param timeMs - time of the observation
 * @param windKmh - wind speed
 * @param raining - rain observed
 * @throws ITNotFoundException - device not found
 * @throws ITParseException - invalid values
 */
public void storeWeather(String deviceId, long timeMs, double windKmh, boolean raining) throws ITNotFoundException, ITParseException {
    Device device = deviceCache.getDevice(deviceId);
    dataStoreService.store(device, List.of(
            DataStorePoint.of("weatherWind", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, windKmh).at(timeMs),
            DataStorePoint.of("weatherRain", DeviceFamilyFieldType.BOOLEAN, DeviceFamilyAggregation.LAST, raining).at(timeMs)
    ));
}
```

## Variant: daily processing over a period

Read a bounded period, in slices, and handle the volume limit:

```java
/**
 * Compute the daily maximum temperature of a device for the local day of the aggregation time
 * @param device - device
 * @param dayStartMs - start of the day (real UTC time)
 * @return the maximum, NaN when there is no value
 * @throws ITParseException - invalid period
 */
public double dailyMax(Device device, long dayStartMs) throws ITParseException {
    try {
        List<DataStoreValue> values = dataStoreService.getBetween(device, "temperature", DeviceFamilyFieldType.DOUBLE,
                DeviceFamilyAggregation.AVG_MIN_MAX, dayStartMs, dayStartMs + 24 * 3_600_000L - 1);
        return values.stream().mapToDouble(v -> ((Number) v.getValue()).doubleValue()).max().orElse(Double.NaN);
    } catch (ITOverQuotaException x) {
        // Too many values for one call: process the day hour by hour
        log.warn("[custom] Too many values for device {}, day processed by hour", device.getId());
        double max = Double.NaN;
        for ( int h = 0 ; h < 24 ; h++ ) {
            long from = dayStartMs + h * 3_600_000L;
            try {
                for ( DataStoreValue v : dataStoreService.getBetween(device, "temperature", DeviceFamilyFieldType.DOUBLE,
                        DeviceFamilyAggregation.AVG_MIN_MAX, from, from + 3_600_000L - 1) ) {
                    double d = ((Number) v.getValue()).doubleValue();
                    if ( Double.isNaN(max) || d > max ) max = d;
                }
            } catch (ITOverQuotaException y) {
                log.error("[custom] Too many values in one hour for device {}", device.getId());
            }
        }
        return max;
    }
}
```

Slugs of the example (custom module):
```
"custom-dew-point-no-family" : "The device has no device family",
"custom-dew-point-no-field" : "The device family has no dew point field",
"custom-dew-point-no-pair" : "The temperature and the humidity do not come from the same frame",
"custom-dew-point-invalid-input" : "The humidity is out of range, the dew point can't be computed",
```
