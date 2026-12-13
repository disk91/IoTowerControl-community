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

import java.util.function.BooleanSupplier;

/**
 * Parameters of one aggregation job, given to the aggregator
 */
public class DataAggregationContext {

    protected final String jobId;
    protected final DataAggregationPeriod period;
    protected final DataCollection collection;
    protected final long fromMs;
    protected final long toMs;
    protected final boolean replay;
    protected final DataAggregationTarget target;
    protected final BooleanSupplier stopRequested;

    /**
     * @param jobId - id of the job in the history
     * @param period - aggregated period
     * @param collection - aggregated collection
     * @param fromMs - start of the period, included (aggregation time)
     * @param toMs - end of the period, excluded (aggregation time)
     * @param replay - true when the period has already been aggregated (replay)
     * @param target - storage of the aggregated values
     * @param stopRequested - true when the instance is stopping
     */
    public DataAggregationContext(String jobId, DataAggregationPeriod period, DataCollection collection, long fromMs,
                                  long toMs, boolean replay, DataAggregationTarget target, BooleanSupplier stopRequested) {
        this.jobId = jobId;
        this.period = period;
        this.collection = collection;
        this.fromMs = fromMs;
        this.toMs = toMs;
        this.replay = replay;
        this.target = target;
        this.stopRequested = stopRequested;
    }

    /**
     * Start of the real time window of the non aggregated values of the period (time field)
     * @return the first real time, included
     */
    public long getRawFromMs() {
        return DataAggregationClock.rawFromMs(fromMs);
    }

    /**
     * End of the real time window of the non aggregated values of the period (time field)
     * @return the last real time, excluded
     */
    public long getRawToMs() {
        return DataAggregationClock.rawToMs(toMs);
    }

    /**
     * True when the instance is stopping, the aggregator should stop (the job is aborted and done again later)
     * @return true to stop
     */
    public boolean isStopRequested() {
        return stopRequested != null && stopRequested.getAsBoolean();
    }

    // ==========================
    // Getters

    public String getJobId() { return jobId; }
    public DataAggregationPeriod getPeriod() { return period; }
    public DataCollection getCollection() { return collection; }
    public long getFromMs() { return fromMs; }
    public long getToMs() { return toMs; }
    public boolean isReplay() { return replay; }
    public DataAggregationTarget getTarget() { return target; }
}
