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

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Period of an aggregation: one job aggregates one period of one collection, the periods are aligned on the
 * aggregation time (local time of the devices written as UTC)
 */
public enum DataAggregationPeriod {
    HOUR("hour", 3_600_000L),
    DAY("day", 86_400_000L);

    private final String value;
    private final long durationMs;

    DataAggregationPeriod(String value, long durationMs) {
        this.value = value;
        this.durationMs = durationMs;
    }

    /**
     * Get the external (JSON) representation of the period
     * @return the period as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Get the duration of the period
     * @return the duration in ms
     */
    public long getDurationMs() {
        return durationMs;
    }

    /**
     * Get a period from its external representation
     * @param value - hour or day
     * @return the period, null when unknown
     */
    public static DataAggregationPeriod fromValue(String value) {
        if ( value == null ) return null;
        for ( DataAggregationPeriod p : values() ) if ( p.value.equalsIgnoreCase(value) ) return p;
        return null;
    }
}
