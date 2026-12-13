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
package com.disk91.devices.interfaces;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * DeviceFamilyAggregation - How a data field is aggregated over a period of time.
 * NONE keeps the values as received, never aggregated, removed after the retention; COMPACT keeps a compact history
 * of values that can't be aggregated (value changes, positions as area and track) to remove the detail sooner.
 * Some aggregations only make sense on numeric scalar values, see isNumericOnly().
 * UNKNOWN is used for any value received from the API not matching a known aggregation, always rejected.
 */
public enum DeviceFamilyAggregation {
    NONE("none", false),                       // No aggregation, best for string, date...
    SUM("sum", true),                          // Sum of the values over the period, ex people counter
    AVG_MIN_MAX("avg_min_max", true),          // Average, min and max over the period, ex temperature
    MIN("min", true),                          // Min value over the period, ex battery level
    MAX("max", true),                          // Max value over the period
    COUNT("count", false),                     // Number of events over the period, ex button pressed
    COUNT_DISTINCT("count_distinct", false),   // Number of distinct values over the period
    FIRST("first", false),                     // First value over the period
    LAST("last", false),                       // Last value over the period
    INCREASE("increase", true),                // Difference between first and last values, ex water meter
    COUNTER("counter", true),                  // Increase with possible counter reset
    COMPACT("compact", false),                 // Kept as value changes (periods of the same value), positions as area and track

    UNKNOWN("unknown", false);

    private final String value;
    private final boolean numericOnly;

    DeviceFamilyAggregation(String value, boolean numericOnly) {
        this.value = value;
        this.numericOnly = numericOnly;
    }

    /**
     * Get the external (JSON) representation of the aggregation
     * @return the aggregation as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Return true when this aggregation can only be applied on numeric scalar fields
     * @return true for numeric-only aggregations
     */
    public boolean isNumericOnly() {
        return numericOnly;
    }

    /**
     * Return true when this aggregation can be applied on an array field
     * @return true for NONE, COUNT, FIRST, LAST, COMPACT
     */
    public boolean isArrayCompatible() {
        return this == NONE || this == COUNT || this == FIRST || this == LAST || this == COMPACT;
    }

    /**
     * Return true when the latitude / longitude fields with this aggregation are processed together as a position
     * (the unit of the field gives its role)
     * @return true for COMPACT
     */
    public boolean isPositionAware() {
        return this == COMPACT;
    }

    /**
     * Get the i18n key of the aggregation name
     * @return kebab-case i18n key
     */
    public String getSlug() {
        return "dev-aggr-" + name().toLowerCase().replace('_', '-');
    }

    /**
     * Get the i18n key of the aggregation detailed description
     * @return kebab-case i18n key
     */
    public String getNoteDetail() {
        return getSlug() + "-note";
    }

    /**
     * Convert an external representation into the enum, case-insensitive
     * @param v - external value
     * @return the matching aggregation or UNKNOWN when not recognized
     */
    @JsonCreator
    public static DeviceFamilyAggregation fromValue(String v) {
        if ( v == null ) return null;
        for ( DeviceFamilyAggregation a : values() ) {
            if ( a.value.equalsIgnoreCase(v.trim()) ) return a;
        }
        return UNKNOWN;
    }
}
