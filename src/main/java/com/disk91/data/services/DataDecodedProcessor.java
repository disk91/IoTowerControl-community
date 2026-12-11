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
package com.disk91.data.services;

import com.disk91.capture.interfaces.AbstractProtocol;
import com.disk91.capture.interfaces.CaptureDataPivot;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.tools.EncryptionHelper;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.DataStorePoint;
import com.disk91.devices.interfaces.DeviceFamilyDecoderType;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.services.DeviceCache;
import com.disk91.devices.services.DeviceFamilyCache;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Decoded data processor: first processor of the pivot chain (id "0" in DefaultProcessorForPivot). It reads the
 * decoded payload of a pivot (object decoder), extracts the fields defined in the data structure of the device family
 * and stores one data point per field through the DataStoreService (non aggregated time series collections).
 */
@Service
public class DataDecodedProcessor {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Id of the processor in the pivot processor chain, first position, can be replaced by another processor
    public static final String PROCESSOR_ID = "0";

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Autowired
    protected DataStoreService dataStoreService;

    private final ObjectMapper mapper = new ObjectMapper();

    // Activity counters, for the monitoring
    protected final AtomicLong framesProcessed = new AtomicLong(0);
    protected final AtomicLong framesRejected = new AtomicLong(0);
    protected final AtomicLong valuesStored = new AtomicLong(0);
    protected final AtomicLong valuesInvalid = new AtomicLong(0);

    /**
     * Pivot chain entry: process a pivot, the errors are logged, never thrown
     * @param pivot - received pivot
     */
    public void process(CaptureDataPivot pivot) {
        if ( !dataConfig.isDataDecodedProcessorEnable() ) return;
        try {
            processPivot(pivot);
        } catch (Exception x) {
            log.error("[data] Decoded data processing failed for a pivot: {}", x.getClass().getSimpleName());
            log.debug("[data] Decoded data processing failure", x);
        }
    }

    /**
     * Extract the data of a pivot and store them. Only the frames received successfully are processed, the device
     * must have a device family with the object decoder. A frame without one of the mandatory fields, or with an
     * invalid mandatory value, is rejected (nothing stored); an invalid optional value is ignored.
     * @param pivot - received pivot
     * @return the number of values stored
     */
    public int processPivot(CaptureDataPivot pivot) {
        if ( pivot == null || pivot.getMetadata() == null ) return 0;
        if ( pivot.getNwkStatus() != CaptureDataPivot.NetworkStatus.NWK_STATUS_SUCCESS ) return 0;
        if ( pivot.getStatus() == CaptureDataPivot.CaptureStatus.CAP_STATUS_FAILURE
                || pivot.getStatus() == CaptureDataPivot.CaptureStatus.CAP_STATUS_REJECTED ) return 0;
        String deviceId = pivot.getMetadata().getDeviceId();
        if ( deviceId == null || deviceId.isEmpty() ) return 0;

        String decoded = decodePayload(pivot.getDecodedPayload());
        if ( decoded == null || decoded.isEmpty() ) return 0;
        if ( decoded.length() > dataConfig.getDataDecodedMaxSize() ) {
            log.warn("[data] Decoded payload of device {} too large ({} chars), ignored", deviceId, decoded.length());
            framesRejected.incrementAndGet();
            return 0;
        }

        // Link the frame with the device and its family
        Device device;
        DeviceFamily family;
        try {
            device = deviceCache.getDevice(deviceId);
        } catch (ITNotFoundException x) {
            log.debug("[data] Device {} not found, decoded data ignored", deviceId);
            return 0;
        }
        if ( device.getFamilyId() == null || device.getFamilyId().isEmpty() ) return 0;
        try {
            family = deviceFamilyCache.getFamily(device.getFamilyId());
        } catch (ITNotFoundException x) {
            log.warn("[data] Family {} of device {} not found, decoded data ignored", device.getFamilyId(), deviceId);
            return 0;
        }
        if ( family.getDataStruct() == null || family.getDataStruct().isEmpty() ) return 0;
        if ( family.getDecoder() != null && family.getDecoder().getType() != null
                && family.getDecoder().getType() != DeviceFamilyDecoderType.OBJECT ) return 0;

        JsonNode root;
        try {
            root = mapper.readTree(decoded);
        } catch (Exception x) {
            log.warn("[data] Decoded payload of device {} is not a valid JSON document", deviceId);
            framesRejected.incrementAndGet();
            return 0;
        }
        if ( root == null || !root.isObject() ) {
            log.warn("[data] Decoded payload of device {} is not a JSON object", deviceId);
            framesRejected.incrementAndGet();
            return 0;
        }

        long timeMs = getDataTime(pivot);

        // Build the data points, the frame is rejected on a mandatory field error
        ArrayList<DataStorePoint> points = new ArrayList<>();
        for ( DevFamilyField f : family.getDataStruct() ) {
            if ( f == null || f.getName() == null ) continue;
            JsonNode n = root.get(f.getName());
            if ( n == null || n.isNull() ) {
                if ( f.getIsMandatory() ) {
                    log.warn("[data] Frame of device {} rejected, mandatory field {} missing", deviceId, f.getName());
                    framesRejected.incrementAndGet();
                    return 0;
                }
                continue;
            }
            Object value;
            try {
                value = DataValueConverter.fromJson(n, f.getType(), f.getIsArray(), dataConfig.getDataStringMaxLength(), dataConfig.getDataArrayMaxSize());
            } catch (ITParseException x) {
                if ( f.getIsMandatory() ) {
                    log.warn("[data] Frame of device {} rejected, mandatory field {} invalid ({})", deviceId, f.getName(), x.getMessage());
                    framesRejected.incrementAndGet();
                    return 0;
                }
                log.debug("[data] Field {} of device {} ignored ({})", f.getName(), deviceId, x.getMessage());
                valuesInvalid.incrementAndGet();
                continue;
            }
            points.add(DataStorePoint.fromField(f, value).at(timeMs));
        }
        if ( points.isEmpty() ) return 0;

        // Storage: aggregation time, encryption and collection routing are done by the data store
        int count;
        try {
            count = dataStoreService.store(device, points);
        } catch (ITParseException x) {
            log.error("[data] Frame of device {} can't be stored ({})", deviceId, x.getMessage());
            framesRejected.incrementAndGet();
            return 0;
        }
        framesProcessed.incrementAndGet();
        valuesStored.addAndGet(count);
        return count;
    }

    /**
     * Get the clear JSON text of the decoded payload of a pivot: "$" + encrypted value (capture key) or base64 text;
     * a plain JSON text is also accepted
     * @param decodedPayload - decoded payload of the pivot
     * @return the JSON text, null when empty or not readable
     */
    protected String decodePayload(String decodedPayload) {
        if ( decodedPayload == null || decodedPayload.isEmpty() ) return null;
        try {
            if ( decodedPayload.startsWith("$") ) {
                return EncryptionHelper.decrypt(decodedPayload.substring(1), AbstractProtocol.IV, commonConfig.getEncryptionKey());
            }
            String t = decodedPayload.trim();
            if ( t.startsWith("{") ) return t;
            return new String(Base64.getDecoder().decode(t), StandardCharsets.UTF_8);
        } catch (Exception x) {
            log.warn("[data] Decoded payload can't be read ({})", x.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Time of the data: the network time of the frame, closest to the measure, the platform reception time when the
     * network time is unknown or in the future
     * @param pivot - received pivot
     * @return the time in ms since epoch
     */
    public long getDataTime(CaptureDataPivot pivot) {
        long rx = ( pivot.getRxTimestampMs() > 0 ) ? pivot.getRxTimestampMs() : Now.NowUtcMs();
        long nwk = pivot.getMetadata().getNwkTimestamp();
        if ( nwk > 0 && nwk <= rx + dataConfig.getDataTimeFutureToleranceMs() ) return nwk;
        return rx;
    }

    // ==========================
    // Monitoring

    public long getFramesProcessed() { return framesProcessed.get(); }
    public long getFramesRejected() { return framesRejected.get(); }
    public long getValuesStored() { return valuesStored.get(); }
    public long getValuesInvalid() { return valuesInvalid.get(); }
}
