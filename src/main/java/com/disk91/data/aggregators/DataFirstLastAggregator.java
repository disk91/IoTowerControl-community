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
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.devices.mdb.entities.Device;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/**
 * Aggregation of the first / last values and of the increase (family field aggregations "first", "last", "increase",
 * collection data_raw_first_last).
 *
 * A raw value does not carry the aggregation of its field: first, last and count are kept for all the fields (any
 * type, arrays), the increase is added for the numeric ones; the read selects the result of the field aggregation.
 *
 * Hourly: the raw values of the local hour (aggregationTime in the period) are read once, in no particular order, into
 * one accumulator per device field (DataFirstLastAccumulator) kept in memory; the results are written at the end, by
 * batch. The increase is the last value of the hour minus the last value before the hour (last of the previous hourly
 * aggregate, otherwise the last raw value within data.aggr.counter.lookback.hours, otherwise the first value of the
 * hour): a consumption between two values of different hours belongs to the hour of the second value, and the
 * increases of the hours add up to the increase of the day.
 * Daily: from the hourly aggregates of the local day, first of the first hour, last of the last hour, sum of the
 * counts and of the increases.
 *
 * Results per device field and period: first, firstTime, last, lastTime (real times), count, increase (numeric fields).
 * The values of an encrypted field stay encrypted as stored (first, last), the increase is encrypted with the device
 * key, with encrypted = true.
 *
 * Not parallelizable: the increase of an hour needs the last value of the previous one.
 */
@Service
public class DataFirstLastAggregator extends DataAbstractAggregator {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String F_FIRST = "first";
    public static final String F_FIRST_TIME = "firstTime";
    public static final String F_LAST = "last";
    public static final String F_LAST_TIME = "lastTime";
    public static final String F_COUNT = "count";
    public static final String F_INCREASE = "increase";

    @Override
    public DataCollection getCollection() {
        return DataCollection.FIRST_LAST;
    }

    @Override
    public boolean isParallelizable() {
        return false;
    }

    @Override
    public long aggregate(DataAggregationContext ctx) throws ITParseException {
        return ( ctx.getPeriod() == DataAggregationPeriod.HOUR ) ? aggregateHour(ctx) : aggregateDay(ctx);
    }

    /**
     * State of one device field during the aggregation of a period
     */
    protected static class FirstLastState {
        protected final String deviceId;
        protected final String name;
        protected boolean encrypted;
        protected final DataFirstLastAccumulator acc = new DataFirstLastAccumulator();
        // Daily: sum of the hourly increases
        protected BigDecimal increase = null;
        protected boolean integral = true;

        protected FirstLastState(String deviceId, String name) {
            this.deviceId = deviceId;
            this.name = name;
        }
    }

    // ==========================
    // Hourly aggregation

    /**
     * Aggregate one local hour from the raw values
     * @param ctx - job context
     * @return number of aggregated values stored
     * @throws ITParseException - read or store failure, stop requested
     */
    protected long aggregateHour(DataAggregationContext ctx) throws ITParseException {
        // Aggregates of the previous hour: start of the increase of this hour
        HashMap<String, DataAggregatedValue> previous = new HashMap<>();
        ctx.getTarget().forEach(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, ctx.getFromMs() - H, ctx.getFromMs(),
                v -> previous.put(key(v.getDeviceId(), v.getName()), v));

        HashMap<String, FirstLastState> states = new HashMap<>();
        streamHour(ctx, rv -> {
            FirstLastState st = states.computeIfAbsent(key(rv.getDeviceId(), rv.getName()), k -> new FirstLastState(rv.getDeviceId(), rv.getName()));
            st.encrypted |= rv.isEncrypted();
            st.acc.add(rv.getTimeMs(), rv.getValue());
        });

        HashMap<String, Optional<Device>> keys = new HashMap<>();
        ArrayList<DataAggregatedValue> out = new ArrayList<>();
        long stored = 0;
        for ( FirstLastState st : states.values() ) {
            if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
            Device dev = st.encrypted ? keyedDevice(keys, st.deviceId) : null;
            BigDecimal last = number(dev, st.acc.getLast(), st.encrypted);
            if ( last != null ) {
                // Numeric field: increase from the last value before the hour
                BigDecimal start = startOf(ctx, st, dev, previous.get(key(st.deviceId, st.name)));
                if ( start == null ) start = number(dev, st.acc.getFirst(), st.encrypted);
                if ( start != null ) {
                    st.increase = last.subtract(start);
                    st.integral = DataCounterAccumulator.isIntegral(last) && DataCounterAccumulator.isIntegral(start);
                }
            }
            out.add(result(ctx, st, dev));
            stored += store(ctx, out, false);
        }
        stored += store(ctx, out, true);
        log.debug("[data] First / last hour {}: {} fields aggregated", label(ctx), stored);
        return stored;
    }

    /**
     * Last value of a numeric field before the hour: last of its previous hourly aggregate, otherwise its last raw value
     * within the lookback window
     * @return the value, null when unknown
     */
    protected BigDecimal startOf(DataAggregationContext ctx, FirstLastState st, Device dev, DataAggregatedValue prev) {
        if ( prev != null && prev.getValues().get(F_LAST) != null ) {
            boolean enc = Boolean.TRUE.equals(prev.getValues().get(F_ENCRYPTED));
            return number(enc ? dev : null, prev.getValues().get(F_LAST), enc);
        }
        DataRawValue before = findLastBefore(ctx, st.deviceId, st.name);
        if ( before == null ) return null;
        return number(dev, before.getValue(), before.isEncrypted());
    }

    // ==========================
    // Daily aggregation

    /**
     * Aggregate one local day from the hourly aggregates of its 24 hours (all aggregated when the day job runs)
     * @param ctx - job context
     * @return number of aggregated values stored
     * @throws ITParseException - read or store failure, stop requested
     */
    protected long aggregateDay(DataAggregationContext ctx) throws ITParseException {
        HashMap<String, FirstLastState> states = new HashMap<>();
        HashMap<String, Optional<Device>> keys = new HashMap<>();
        ctx.getTarget().forEach(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, ctx.getFromMs(), ctx.getToMs(), v -> {
            FirstLastState st = states.computeIfAbsent(key(v.getDeviceId(), v.getName()), k -> new FirstLastState(v.getDeviceId(), v.getName()));
            Map<String, Object> m = v.getValues();
            boolean enc = Boolean.TRUE.equals(m.get(F_ENCRYPTED));
            st.encrypted |= enc;
            st.acc.merge(asTime(m.get(F_FIRST_TIME)), m.get(F_FIRST), asTime(m.get(F_LAST_TIME)), m.get(F_LAST), asLong(m.get(F_COUNT)));
            if ( m.get(F_INCREASE) != null ) {
                BigDecimal inc = decimal(enc ? keyedDevice(keys, st.deviceId) : null, m.get(F_INCREASE), enc);
                if ( inc != null ) {
                    st.increase = ( st.increase == null ) ? inc : st.increase.add(inc);
                    if ( !DataCounterAccumulator.isIntegral(inc) ) st.integral = false;
                }
            }
        });

        ArrayList<DataAggregatedValue> out = new ArrayList<>();
        long stored = 0;
        for ( FirstLastState st : states.values() ) {
            if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
            if ( st.acc.getCount() == 0 ) continue;
            out.add(result(ctx, st, st.encrypted ? keyedDevice(keys, st.deviceId) : null));
            stored += store(ctx, out, false);
        }
        stored += store(ctx, out, true);
        log.debug("[data] First / last day {}: {} fields aggregated", label(ctx), stored);
        return stored;
    }

    // ==========================
    // Tools

    /**
     * Build the aggregated value of a device field: first and last as stored, increase encrypted when the field is
     * (omitted when the device key is missing)
     * @throws ITParseException - encryption failure
     */
    protected DataAggregatedValue result(DataAggregationContext ctx, FirstLastState st, Device dev) throws ITParseException {
        DataFirstLastAccumulator a = st.acc;
        DataAggregatedValue v = DataAggregatedValue.of(st.deviceId, st.name, ctx.getFromMs())
                .with(F_FIRST, a.getFirst())
                .with(F_FIRST_TIME, new Date(a.getFirstTimeMs()))
                .with(F_LAST, a.getLast())
                .with(F_LAST_TIME, new Date(a.getLastTimeMs()))
                .with(F_COUNT, a.getCount());
        if ( st.increase != null && ( !st.encrypted || dev != null ) ) {
            // The increase of an encrypted field is never stored in clear
            v.with(F_INCREASE, protect(st.encrypted ? dev : null, DataCounterAccumulator.toStored(st.increase, st.integral)));
        }
        if ( st.encrypted ) v.with(F_ENCRYPTED, true);
        return v;
    }

    /**
     * Numeric value of a stored scalar, decrypted when needed; arrays, clear texts and booleans are not numbers
     * @return the number, null otherwise (or when the device key is missing)
     */
    protected BigDecimal number(Device dev, Object stored, boolean encrypted) {
        if ( stored == null || stored instanceof Collection<?> || stored instanceof Boolean ) return null;
        // A clear text is never a number (ex: "0042" code); an encrypted value is decrypted to know
        if ( !encrypted && !(stored instanceof Number) ) return null;
        if ( encrypted && dev == null ) return null;
        return decimal(dev, stored, encrypted);
    }
}
