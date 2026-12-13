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

import java.math.BigDecimal;
import java.util.*;

/**
 * Aggregation of the numeric measures (family field aggregations "sum", "avg_min_max", "min", "max", collection
 * data_raw_calc).
 *
 * A raw value does not carry the aggregation of its field: the same statistics are computed for all the fields, the
 * read selects the one of the field aggregation (and keeps working when the aggregation of a field changes).
 *
 * Hourly: the raw values of the local hour (aggregationTime in the period) are read once, in no particular order, into
 * one accumulator per device field (DataCalcAccumulator) kept in memory; the results are written at the end, by batch.
 * Daily: merge of the hourly statistics of the local day (exact: sum of the sums, min of the min, max of the max, sum
 * of the counts, average = sum / count).
 *
 * Results per device field and period: count, sum, min, max, avg. For an encrypted field, sum, min, max and avg are
 * encrypted with the device key, with encrypted = true (count stays clear).
 *
 * Parallelizable: a period does not depend on the previous one.
 */
@Service
public class DataCalcAggregator extends DataAbstractAggregator {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String F_COUNT = "count";
    public static final String F_SUM = "sum";
    public static final String F_MIN = "min";
    public static final String F_MAX = "max";
    public static final String F_AVG = "avg";

    @Override
    public DataCollection getCollection() {
        return DataCollection.CALCULATION;
    }

    @Override
    public boolean isParallelizable() {
        return true;
    }

    @Override
    public long aggregate(DataAggregationContext ctx) throws ITParseException {
        return ( ctx.getPeriod() == DataAggregationPeriod.HOUR ) ? aggregateHour(ctx) : aggregateDay(ctx);
    }

    /**
     * State of one device field during the aggregation of a period
     */
    protected static class CalcState {
        protected final String deviceId;
        protected final String name;
        protected boolean encrypted;
        protected Device device;            // with its key, only for the encrypted fields
        protected boolean skip;             // values can't be decrypted
        protected long ignored;             // values that are not numbers
        protected final DataCalcAccumulator acc = new DataCalcAccumulator();

        protected CalcState(String deviceId, String name) {
            this.deviceId = deviceId;
            this.name = name;
        }
    }

    /**
     * Aggregate one local hour from the raw values
     * @param ctx - job context
     * @return number of aggregated values stored
     * @throws ITParseException - read or store failure, stop requested
     */
    protected long aggregateHour(DataAggregationContext ctx) throws ITParseException {
        HashMap<String, CalcState> states = new HashMap<>();
        HashMap<String, Optional<Device>> keys = new HashMap<>();
        streamHour(ctx, rv -> {
            CalcState st = states.computeIfAbsent(key(rv.getDeviceId(), rv.getName()), k -> new CalcState(rv.getDeviceId(), rv.getName()));
            if ( st.skip ) return;
            if ( rv.isEncrypted() ) {
                st.encrypted = true;
                if ( st.device == null ) st.device = keyedDevice(keys, st.deviceId);
                if ( st.device == null ) {
                    // Device removed or without key: its encrypted values can't be aggregated
                    st.skip = true;
                    return;
                }
            }
            BigDecimal v = decimal(st.device, rv.getValue(), rv.isEncrypted());
            if ( v == null ) st.ignored++;
            else st.acc.add(v);
        });
        return write(ctx, states);
    }

    /**
     * Aggregate one local day from the hourly statistics of its 24 hours (all aggregated when the day job runs)
     * @param ctx - job context
     * @return number of aggregated values stored
     * @throws ITParseException - read or store failure, stop requested
     */
    protected long aggregateDay(DataAggregationContext ctx) throws ITParseException {
        HashMap<String, CalcState> states = new HashMap<>();
        HashMap<String, Optional<Device>> keys = new HashMap<>();
        ctx.getTarget().forEach(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, ctx.getFromMs(), ctx.getToMs(), v -> {
            CalcState st = states.computeIfAbsent(key(v.getDeviceId(), v.getName()), k -> new CalcState(v.getDeviceId(), v.getName()));
            if ( st.skip ) return;
            Map<String, Object> m = v.getValues();
            boolean enc = Boolean.TRUE.equals(m.get(F_ENCRYPTED));
            if ( enc ) {
                st.encrypted = true;
                if ( st.device == null ) st.device = keyedDevice(keys, st.deviceId);
                if ( st.device == null ) {
                    st.skip = true;
                    return;
                }
            }
            st.acc.merge(asLong(m.get(F_COUNT)), decimal(st.device, m.get(F_SUM), enc), decimal(st.device, m.get(F_MIN), enc),
                    decimal(st.device, m.get(F_MAX), enc));
        });
        return write(ctx, states);
    }

    /**
     * Write the statistics of all the device fields of the period, by batch
     * @param ctx - job context
     * @param states - device fields of the period
     * @return number of aggregated values stored
     * @throws ITParseException - store or encryption failure, stop requested
     */
    protected long write(DataAggregationContext ctx, HashMap<String, CalcState> states) throws ITParseException {
        ArrayList<DataAggregatedValue> out = new ArrayList<>();
        long stored = 0;
        long ignored = 0;
        for ( CalcState st : states.values() ) {
            if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
            ignored += st.ignored;
            if ( st.skip || st.acc.getCount() == 0 ) continue;
            DataCalcAccumulator a = st.acc;
            Device enc = st.encrypted ? st.device : null;
            DataAggregatedValue v = DataAggregatedValue.of(st.deviceId, st.name, ctx.getFromMs())
                    .with(F_COUNT, a.getCount())
                    .with(F_SUM, protect(enc, DataCounterAccumulator.toStored(a.getSum(), a.isIntegral())))
                    .with(F_MIN, protect(enc, DataCounterAccumulator.toStored(a.getMin(), a.isIntegral())))
                    .with(F_MAX, protect(enc, DataCounterAccumulator.toStored(a.getMax(), a.isIntegral())))
                    .with(F_AVG, protect(enc, a.getAvg().doubleValue()));
            if ( enc != null ) v.with(F_ENCRYPTED, true);
            out.add(v);
            stored += store(ctx, out, false);
        }
        stored += store(ctx, out, true);
        if ( ignored > 0 ) log.warn("[data] Calc {} {}: {} values ignored, not numbers", ctx.getPeriod().getValue(), label(ctx), ignored);
        log.debug("[data] Calc {} {}: {} fields aggregated", ctx.getPeriod().getValue(), label(ctx), stored);
        return stored;
    }
}
