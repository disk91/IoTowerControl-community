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
 * Resolution of the data returned by a query, chosen from the length of the requested period (or by the caller, a
 * resolution finer than the one of the period is refused):
 * - RAW: the non aggregated data, period up to data.query.raw.max.hours (72h by default)
 * - HOUR: hourly aggregates, period up to data.query.hour.max.days (31 days by default)
 * - DAY: daily aggregates, any period
 */
public enum DataResolution {
    RAW("raw", null),
    HOUR("hour", DataAggregationPeriod.HOUR),
    DAY("day", DataAggregationPeriod.DAY);

    private final String value;
    private final DataAggregationPeriod period;

    DataResolution(String value, DataAggregationPeriod period) {
        this.value = value;
        this.period = period;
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
     * Aggregation period of the resolution
     * @return HOUR / DAY, null for RAW
     */
    public DataAggregationPeriod getPeriod() {
        return period;
    }

    /**
     * Choose the resolution of a query from the length of the requested period
     * @param fromMs - start of the period (ms since epoch)
     * @param toMs - end of the period (ms since epoch)
     * @param rawMaxHours - longest period returned with the non aggregated data, in hours
     * @param hourMaxDays - longest period returned with the hourly aggregates, in days
     * @return RAW up to rawMaxHours, HOUR up to hourMaxDays, DAY above
     */
    public static DataResolution fromPeriod(long fromMs, long toMs, int rawMaxHours, int hourMaxDays) {
        if ( toMs - fromMs <= rawMaxHours * 3_600_000L ) return RAW;
        if ( toMs - fromMs <= hourMaxDays * 86_400_000L ) return HOUR;
        return DAY;
    }

    /**
     * True when the resolution can be used for a period: the same as the one chosen for the period, or coarser
     * @param fromMs - start of the period
     * @param toMs - end of the period
     * @param rawMaxHours - longest period returned with the non aggregated data, in hours
     * @param hourMaxDays - longest period returned with the hourly aggregates, in days
     * @return true when allowed
     */
    public boolean isAllowed(long fromMs, long toMs, int rawMaxHours, int hourMaxDays) {
        return this.ordinal() >= fromPeriod(fromMs, toMs, rawMaxHours, hourMaxDays).ordinal();
    }

    /**
     * Get a resolution from its external representation
     * @param v - raw, hour, day; null, empty or auto for the automatic choice
     * @return the resolution, null for the automatic choice
     * @throws IllegalArgumentException - unknown value
     */
    public static DataResolution fromValue(String v) {
        if ( v == null || v.isBlank() || "auto".equalsIgnoreCase(v.trim()) ) return null;
        for ( DataResolution r : values() ) if ( r.value.equalsIgnoreCase(v.trim()) ) return r;
        throw new IllegalArgumentException("unknown resolution");
    }
}
