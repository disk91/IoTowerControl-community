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
package com.disk91.data.interfaces;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One aggregated value: a field of a device over one period, with the values of its aggregation (ex: min, max, avg,
 * count). Independent of the target storage.
 */
public class DataAggregatedValue {

    protected String deviceId;
    protected String name;
    // Start of the period (aggregation time)
    protected long timeMs;
    // Aggregation results, the keys "time" and "meta" are reserved
    protected LinkedHashMap<String, Object> values = new LinkedHashMap<>();

    public DataAggregatedValue() {}

    /**
     * Create an aggregated value
     * @param deviceId - device id
     * @param name - field name
     * @param timeMs - start of the period (aggregation time)
     * @return the value, without aggregation results
     */
    public static DataAggregatedValue of(String deviceId, String name, long timeMs) {
        DataAggregatedValue v = new DataAggregatedValue();
        v.deviceId = deviceId;
        v.name = name;
        v.timeMs = timeMs;
        return v;
    }

    /**
     * Add an aggregation result (fluent)
     * @param key - result name (ex: min)
     * @param value - result
     * @return this
     */
    public DataAggregatedValue with(String key, Object value) {
        this.values.put(key, value);
        return this;
    }

    // ==========================
    // Getters & Setters

    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public long getTimeMs() { return timeMs; }
    public void setTimeMs(long timeMs) { this.timeMs = timeMs; }
    public Map<String, Object> getValues() { return values; }
}
