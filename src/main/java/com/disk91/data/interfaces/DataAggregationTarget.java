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

import com.disk91.common.tools.exceptions.ITParseException;

import java.util.List;
import java.util.function.Consumer;

/**
 * Storage of the aggregated values. MongoDB time series collections today (DataAggregationMongoTarget), other storages
 * (files) can be added by implementing this interface as a Spring bean and selecting it with data.aggr.target.
 */
public interface DataAggregationTarget {

    /**
     * Type of the target, selected with data.aggr.target
     * @return the type
     */
    DataAggregationTargetType getType();

    /**
     * Prepare the storage (collections, indexes, folders...), called once at start
     */
    void init();

    /**
     * Remove the aggregated values of a collection over a period, done before each aggregation of the period (replay)
     * @param collection - aggregated collection
     * @param period - period type
     * @param fromMs - start of the period, included (aggregation time)
     * @param toMs - end of the period, excluded
     * @return number of values removed
     * @throws ITParseException - storage error
     */
    long deletePeriod(DataCollection collection, DataAggregationPeriod period, long fromMs, long toMs) throws ITParseException;

    /**
     * Store aggregated values
     * @param collection - aggregated collection
     * @param period - period type
     * @param values - values to store
     * @return number of values stored
     * @throws ITParseException - storage error
     */
    int store(DataCollection collection, DataAggregationPeriod period, List<DataAggregatedValue> values) throws ITParseException;

    /**
     * Read the aggregated values of a collection over a period (ex: the daily aggregation reads the hourly values),
     * without loading them all in memory
     * @param collection - aggregated collection
     * @param period - period type of the values read
     * @param fromMs - first period start, included (aggregation time)
     * @param toMs - last period start, excluded
     * @param consumer - called for each value
     * @throws ITParseException - storage error
     */
    void forEach(DataCollection collection, DataAggregationPeriod period, long fromMs, long toMs, Consumer<DataAggregatedValue> consumer) throws ITParseException;
}
