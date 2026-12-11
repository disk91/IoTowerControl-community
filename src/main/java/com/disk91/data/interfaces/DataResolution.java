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
 * Resolution of the data returned by a query, chosen from the length of the requested period:
 * - RAW: the non aggregated data, period up to data.query.raw.max.hours (72h by default)
 * - HOUR: hourly aggregates (not yet available, an empty result is returned)
 * - DAY: daily aggregates (not yet available, an empty result is returned)
 */
public enum DataResolution {
    RAW("raw", true),
    HOUR("hour", false),
    DAY("day", false);

    private final String value;
    private final boolean available;

    DataResolution(String value, boolean available) {
        this.value = value;
        this.available = available;
    }

    /**
     * Get the external (JSON) representation of the resolution
     * @return the resolution as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * True when the data of this resolution can be returned (the aggregations are not yet implemented)
     * @return true for RAW
     */
    public boolean isAvailable() {
        return available;
    }

    /**
     * Choose the resolution of a query from the length of the requested period
     * @param fromMs - start of the period (ms since epoch)
     * @param toMs - end of the period (ms since epoch)
     * @param rawMaxHours - longest period returned with the non aggregated data, in hours
     * @return RAW up to rawMaxHours, HOUR above
     */
    public static DataResolution fromPeriod(long fromMs, long toMs, int rawMaxHours) {
        if ( toMs - fromMs <= rawMaxHours * 3_600_000L ) return RAW;
        // The daily aggregates will be chosen above a longer period once the aggregations exist
        return HOUR;
    }
}
