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

import com.disk91.devices.interfaces.DeviceFamilyAggregation;

/**
 * Storage collections of the non aggregated data. The data are routed by the aggregation of their family field, the
 * data of one collection share the same aggregation process, whatever their nature:
 * - NONE: no aggregation (none), kept for a configured duration
 * - CALCULATION: sum, avg_min_max, min, max, same processing (sum, count, min, max of the values)
 * - COUNT: count of the values
 * - COUNT_DISTINCT: count of the distinct values, the daily aggregate can't be computed from the hourly ones
 * - FIRST_LAST: first, last, increase, both boundaries of the period are kept
 * - COUNTER: increase with possible reset, all the values of the period are processed
 * - COMPACT: values that can't be aggregated kept as changes (periods of the same value), positions as area and track
 */
public enum DataCollection {
    NONE("data_raw_none"),
    CALCULATION("data_raw_calc"),
    COUNT("data_raw_count"),
    COUNT_DISTINCT("data_raw_count_distinct"),
    FIRST_LAST("data_raw_first_last"),
    COUNTER("data_raw_counter"),
    COMPACT("data_raw_compact");

    private final String collectionName;

    DataCollection(String collectionName) {
        this.collectionName = collectionName;
    }

    /**
     * Get the MongoDB collection name of the non aggregated data
     * @return the collection name
     */
    public String getCollectionName() {
        return collectionName;
    }

    /**
     * Get a collection from its MongoDB name
     * @param name - collection name (data_raw_calc...)
     * @return the collection, null when unknown
     */
    public static DataCollection fromCollectionName(String name) {
        if ( name == null ) return null;
        for ( DataCollection c : values() ) if ( c.collectionName.equals(name) ) return c;
        return null;
    }

    /**
     * Get the collection where the values of a field with the given aggregation are stored
     * @param aggregation - aggregation of the family field, null or unknown are stored as NONE
     * @return the storage collection
     */
    public static DataCollection fromAggregation(DeviceFamilyAggregation aggregation) {
        if ( aggregation == null ) return NONE;
        return switch ( aggregation ) {
            case SUM, AVG_MIN_MAX, MIN, MAX -> CALCULATION;
            case COUNT -> COUNT;
            case COUNT_DISTINCT -> COUNT_DISTINCT;
            case FIRST, LAST, INCREASE -> FIRST_LAST;
            case COUNTER -> COUNTER;
            case COMPACT -> COMPACT;
            default -> NONE;
        };
    }
}
