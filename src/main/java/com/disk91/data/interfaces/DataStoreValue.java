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

/**
 * One data point read with DataStoreService: value of a field of a device at a time. The value is in clear (decrypted)
 * with its native type: Long (integer), Double (double), Boolean, String, or a list of them for an array.
 */
public class DataStoreValue {

    // Field name
    protected String name;

    // Real UTC time of the value (ms since epoch)
    protected long timeMs;

    // Local time of the device written as UTC (see Device.getAggregationTimeMs)
    protected long aggregationTimeMs;

    // Clear value
    protected Object value;

    public DataStoreValue(String name, long timeMs, long aggregationTimeMs, Object value) {
        this.name = name;
        this.timeMs = timeMs;
        this.aggregationTimeMs = aggregationTimeMs;
        this.value = value;
    }

    // ==========================
    // Getters

    public String getName() {
        return name;
    }

    public long getTimeMs() {
        return timeMs;
    }

    public long getAggregationTimeMs() {
        return aggregationTimeMs;
    }

    public Object getValue() {
        return value;
    }
}
