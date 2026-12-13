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
package com.disk91.data.aggregators;

import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.interfaces.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Aggregation of the number of values (family field aggregation "count", collection data_raw_count), ex: number of
 * button presses, of events.
 *
 * Hourly: the raw values of the local hour are read once, in no particular order, one counter per device field kept
 * in memory, the results are written at the end by batch. The values are never decrypted (only counted).
 * Daily: sum of the hourly counts of the local day.
 *
 * Results per device field and period: count, firstTime, lastTime (real times of the first and last values).
 *
 * Parallelizable: a period does not depend on the previous one.
 */
@Service
public class DataCountAggregator extends DataAbstractAggregator {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String F_COUNT = "count";
    public static final String F_FIRST_TIME = "firstTime";
    public static final String F_LAST_TIME = "lastTime";

    @Override
    public DataCollection getCollection() {
        return DataCollection.COUNT;
    }

    @Override
    public boolean isParallelizable() {
        return true;
    }

    /**
     * Count of one device field during the aggregation of a period
     */
    protected static class CountState {
        protected final String deviceId;
        protected final String name;
        protected long count = 0;
        protected long firstTimeMs = Long.MAX_VALUE;
        protected long lastTimeMs = Long.MIN_VALUE;

        protected CountState(String deviceId, String name) {
            this.deviceId = deviceId;
            this.name = name;
        }

        protected void add(long count, long firstTimeMs, long lastTimeMs) {
            if ( count <= 0 ) return;
            this.count += count;
            this.firstTimeMs = Math.min(this.firstTimeMs, firstTimeMs);
            this.lastTimeMs = Math.max(this.lastTimeMs, lastTimeMs);
        }
    }

    @Override
    public long aggregate(DataAggregationContext ctx) throws ITParseException {
        HashMap<String, CountState> states = new HashMap<>();
        if ( ctx.getPeriod() == DataAggregationPeriod.HOUR ) {
            // Hourly: from the raw values
            streamRaw(ctx, rv -> states.computeIfAbsent(key(rv.getDeviceId(), rv.getName()), k -> new CountState(rv.getDeviceId(), rv.getName()))
                    .add(1, rv.getTimeMs(), rv.getTimeMs()));
        } else {
            // Daily: sum of the hourly counts
            ctx.getTarget().forEach(DataCollection.COUNT, DataAggregationPeriod.HOUR, ctx.getFromMs(), ctx.getToMs(), v ->
                    states.computeIfAbsent(key(v.getDeviceId(), v.getName()), k -> new CountState(v.getDeviceId(), v.getName()))
                            .add(asLong(v.getValues().get(F_COUNT)), asTime(v.getValues().get(F_FIRST_TIME)), asTime(v.getValues().get(F_LAST_TIME))));
        }

        ArrayList<DataAggregatedValue> out = new ArrayList<>();
        long stored = 0;
        for ( CountState st : states.values() ) {
            if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
            if ( st.count == 0 ) continue;
            out.add(DataAggregatedValue.of(st.deviceId, st.name, ctx.getFromMs())
                    .with(F_COUNT, st.count)
                    .with(F_FIRST_TIME, new Date(st.firstTimeMs))
                    .with(F_LAST_TIME, new Date(st.lastTimeMs)));
            stored += store(ctx, out, false);
        }
        stored += store(ctx, out, true);
        log.debug("[data] Count {} {}: {} fields aggregated", ctx.getPeriod().getValue(), label(ctx), stored);
        return stored;
    }
}
