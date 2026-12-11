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
package com.disk91.data.mdb.entities;

import org.bson.Document;

import java.util.Date;

/**
 * Non aggregated data point: one value of one field of a device family, received in one frame. Stored as one
 * measurement of a MongoDB time series collection (DataCollection, given by the aggregation of the field):
 * <pre>
 * { "time": Date, "meta": { "deviceId": "...", "name": "..." }, "aggregationTime": Date, "value": ... }
 * </pre>
 * - time is the time field (real UTC time), meta the meta field: MongoDB groups the measurements of one field of
 *   one device in buckets and compresses them by column, the field names are stored once per bucket.
 * - aggregationTime is the local time of the device written as UTC (see Device.getAggregationTimeMs).
 * - value keeps its native type: Long (integer), Double (double), Boolean, String, or a list of them for an array.
 *   An encrypted field is stored in encryptedValue instead of value: encrypted string (base64) of the value, list of
 *   encrypted strings for an array.
 * The type, array and aggregation of a field are given by the device family and the collection, they are not stored.
 */
public class DataRawValue {

    // Document field names, used by the queries, the indexes and the shard key
    public static final String F_TIME = "time";
    public static final String F_META = "meta";
    public static final String F_DEVICE_ID = "deviceId";
    public static final String F_NAME = "name";
    public static final String F_META_DEVICE_ID = F_META + "." + F_DEVICE_ID;
    public static final String F_META_NAME = F_META + "." + F_NAME;
    public static final String F_AGGREGATION_TIME = "aggregationTime";
    public static final String F_VALUE = "value";
    public static final String F_ENCRYPTED_VALUE = "encryptedValue";

    // Device id (meta field, shard key prefix)
    protected String deviceId;

    // Family field name (meta field)
    protected String name;

    // Real UTC time of the value in ms since epoch (time field)
    protected long timeMs;

    // Local time of the device written as UTC (see Device.getAggregationTimeMs), used by the aggregations
    protected long aggregationTimeMs;

    // The value is encrypted with the device key
    protected boolean encrypted;

    // Value, native type or encrypted string, list for an array
    protected Object value;

    /**
     * Build the measurement stored in the time series collection
     * @return the document to insert
     */
    public Document toDocument() {
        return new Document(F_TIME, new Date(timeMs))
                .append(F_META, new Document(F_DEVICE_ID, deviceId).append(F_NAME, name))
                .append(F_AGGREGATION_TIME, new Date(aggregationTimeMs))
                .append(encrypted ? F_ENCRYPTED_VALUE : F_VALUE, value);
    }

    /**
     * Read a measurement of a time series collection, the fields not projected are left empty
     * @param doc - stored document
     * @return the data point, null when the document has no time
     */
    public static DataRawValue fromDocument(Document doc) {
        if ( doc == null || !(doc.get(F_TIME) instanceof Date t) ) return null;
        DataRawValue r = new DataRawValue();
        r.timeMs = t.getTime();
        if ( doc.get(F_META) instanceof Document m ) {
            r.deviceId = m.getString(F_DEVICE_ID);
            r.name = m.getString(F_NAME);
        }
        if ( doc.get(F_AGGREGATION_TIME) instanceof Date at ) r.aggregationTimeMs = at.getTime();
        if ( doc.containsKey(F_ENCRYPTED_VALUE) ) {
            r.encrypted = true;
            r.value = doc.get(F_ENCRYPTED_VALUE);
        } else {
            r.value = doc.get(F_VALUE);
        }
        return r;
    }

    // ==========================
    // Getters & Setters

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public long getTimeMs() {
        return timeMs;
    }

    public void setTimeMs(long timeMs) {
        this.timeMs = timeMs;
    }

    public long getAggregationTimeMs() {
        return aggregationTimeMs;
    }

    public void setAggregationTimeMs(long aggregationTimeMs) {
        this.aggregationTimeMs = aggregationTimeMs;
    }

    public boolean isEncrypted() {
        return encrypted;
    }

    public void setEncrypted(boolean encrypted) {
        this.encrypted = encrypted;
    }

    public Object getValue() {
        return value;
    }

    public void setValue(Object value) {
        this.value = value;
    }
}
