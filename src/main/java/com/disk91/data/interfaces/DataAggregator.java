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

/**
 * Aggregation method of one collection of non aggregated data. A Spring bean implementing this interface is registered
 * automatically by the aggregation framework (DataAggregationService), which schedules it: one job per period (hour,
 * then day) with traceability (history, metrics, audit), parallelism, catch up and replay. The aggregator only
 * computes one period.
 */
public interface DataAggregator {

    /**
     * Collection processed by this aggregator, one aggregator per collection
     * @return the collection
     */
    DataCollection getCollection();

    /**
     * True when several periods of the collection can be aggregated in parallel: the aggregation of a period does not
     * need the result of the previous one (ex: sum, min, max). False for the aggregations relying on the previous period
     * (ex: counter increase from the last value of the previous period)
     * @return true when the periods are independent
     */
    default boolean isParallelizable() {
        return false;
    }

    /**
     * Aggregate one period of the collection. The results of the period have already been removed from the target
     * (first execution or replay). HOUR: from the non aggregated values (aggregation time in [from, to[, time in
     * [rawFrom, rawTo[). DAY: from the hourly results of the target. The method must be idempotent and stop early when
     * ctx.isStopRequested() is true.
     * @param ctx - period, collection, target
     * @return number of aggregated values stored
     * @throws ITParseException - the aggregation failed, the period is retried later (the message is a short slug)
     */
    long aggregate(DataAggregationContext ctx) throws ITParseException;
}
