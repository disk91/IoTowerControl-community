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
import com.disk91.devices.mdb.entities.Device;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Aggregation of the number of distinct values (family field aggregation "count_distinct", collection
 * data_raw_count_distinct), ex: number of different badges or devices seen.
 *
 * The distinct values of a day can't be computed from the hours (a value seen in two hours would be counted twice):
 * the hours and the days are both aggregated from the raw values of their local period, read once in no particular
 * order, the distinct values of each device field kept in memory (DataDistinctAccumulator, 64 bits hashes, at most
 * data.aggr.distinct.max.values per field), the results written at the end by batch. Encrypted values are decrypted
 * with the device key to be compared (only their hash is kept, never stored).
 *
 * When the raw values of a day are no longer complete (retention, replay of an old day), a field having less raw
 * values in the day than in its hourly aggregates gets the highest of its hourly distinct counts if larger (lower
 * bound), flagged partial.
 *
 * Results per device field and period: distinct, count (values), capped (true when the limit of distinct values was
 * reached, the distinct count is then a lower bound), partial (day only, see above).
 *
 * Parallelizable: a period does not depend on the previous one.
 */
@Service
public class DataCountDistinctAggregator extends DataAbstractAggregator {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String F_DISTINCT = "distinct";
    public static final String F_COUNT = "count";
    public static final String F_CAPPED = "capped";
    public static final String F_PARTIAL = "partial";

    @Override
    public DataCollection getCollection() {
        return DataCollection.COUNT_DISTINCT;
    }

    @Override
    public boolean isParallelizable() {
        return true;
    }

    /**
     * State of one device field during the aggregation of a period
     */
    protected static class DistinctState {
        protected final String deviceId;
        protected final String name;
        protected final DataDistinctAccumulator acc;
        protected Device device;            // with its key, only for the encrypted fields
        protected boolean skip;             // values can't be decrypted
        // Daily: from the hourly aggregates, to detect raw values no longer complete
        protected long hourlyCount = 0;
        protected long hourlyMaxDistinct = 0;
        protected boolean hourlyCapped = false;

        protected DistinctState(String deviceId, String name, int maxValues) {
            this.deviceId = deviceId;
            this.name = name;
            this.acc = new DataDistinctAccumulator(maxValues);
        }
    }

    @Override
    public long aggregate(DataAggregationContext ctx) throws ITParseException {
        int max = dataConfig.getDataAggrDistinctMaxValues();
        HashMap<String, DistinctState> states = new HashMap<>();
        HashMap<String, Optional<Device>> keys = new HashMap<>();
        streamRaw(ctx, rv -> {
            DistinctState st = states.computeIfAbsent(key(rv.getDeviceId(), rv.getName()), k -> new DistinctState(rv.getDeviceId(), rv.getName(), max));
            if ( st.skip || rv.getValue() == null ) return;
            String clear;
            if ( rv.isEncrypted() ) {
                if ( st.device == null ) st.device = keyedDevice(keys, st.deviceId);
                if ( st.device == null ) {
                    // Device removed or without key: its encrypted values can't be compared
                    st.skip = true;
                    return;
                }
                clear = dataStoreService.decryptToString(st.device, rv.getValue());
            } else {
                clear = String.valueOf(rv.getValue());
            }
            st.acc.add(clear);
        });

        if ( ctx.getPeriod() == DataAggregationPeriod.DAY ) {
            // Hourly aggregates of the day: lower bound when the raw values are no longer complete
            ctx.getTarget().forEach(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.HOUR, ctx.getFromMs(), ctx.getToMs(), v -> {
                DistinctState st = states.computeIfAbsent(key(v.getDeviceId(), v.getName()), k -> new DistinctState(v.getDeviceId(), v.getName(), max));
                st.hourlyCount += asLong(v.getValues().get(F_COUNT));
                st.hourlyMaxDistinct = Math.max(st.hourlyMaxDistinct, asLong(v.getValues().get(F_DISTINCT)));
                st.hourlyCapped |= Boolean.TRUE.equals(v.getValues().get(F_CAPPED));
            });
        }

        ArrayList<DataAggregatedValue> out = new ArrayList<>();
        long stored = 0;
        long capped = 0;
        long partial = 0;
        for ( DistinctState st : states.values() ) {
            if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
            DataDistinctAccumulator a = st.acc;
            long distinct = a.getDistinct();
            long count = a.getCount();
            boolean isCapped = a.isCapped();
            boolean isPartial = false;
            if ( st.hourlyCount > count ) {
                // Raw values removed since the hours were aggregated: keep the best known lower bound
                isPartial = true;
                distinct = Math.max(distinct, st.hourlyMaxDistinct);
                count = st.hourlyCount;
                isCapped |= st.hourlyCapped;
            }
            if ( count == 0 || distinct == 0 ) continue;
            DataAggregatedValue v = DataAggregatedValue.of(st.deviceId, st.name, ctx.getFromMs())
                    .with(F_DISTINCT, distinct)
                    .with(F_COUNT, count);
            if ( isCapped ) {
                v.with(F_CAPPED, true);
                capped++;
            }
            if ( isPartial ) {
                v.with(F_PARTIAL, true);
                partial++;
            }
            out.add(v);
            stored += store(ctx, out, false);
        }
        stored += store(ctx, out, true);
        if ( capped > 0 ) log.warn("[data] Count distinct {} {}: {} fields over {} distinct values, lower bound stored", ctx.getPeriod().getValue(), label(ctx), capped, max);
        if ( partial > 0 ) log.warn("[data] Count distinct {} {}: {} fields with raw values no longer complete, lower bound stored", ctx.getPeriod().getValue(), label(ctx), partial);
        log.debug("[data] Count distinct {} {}: {} fields aggregated", ctx.getPeriod().getValue(), label(ctx), stored);
        return stored;
    }
}
