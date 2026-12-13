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
import com.disk91.data.config.DataConfig;
import com.disk91.data.services.DataStoreService;
import com.disk91.devices.mdb.entities.Device;
import com.mongodb.MongoException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.Sorts;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/**
 * Aggregation of the counters with reset (family field aggregation "counter", collection data_raw_counter).
 *
 * Hourly: the values of each device field of the local hour (aggregationTime in the period) are read in time order,
 * the increase is computed with the resets (DataCounterAccumulator), starting from the last value of the counter
 * before the hour (previous hourly aggregate, otherwise the last raw value within the lookback window).
 * Daily: sum of the hourly aggregates of the local day.
 *
 * Results per device field and period: increase, last (value at the end of the period, start of the next one),
 * lastTime (real time of the last value), count (values), resets. The aggregates of an encrypted field are encrypted
 * with the device key (increase and last), with encrypted = true.
 *
 * Not parallelizable: an hour needs the last value of the previous one.
 */
@Service
public class DataCounterAggregator implements DataAggregator {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String F_INCREASE = "increase";
    public static final String F_LAST = "last";
    public static final String F_LAST_TIME = "lastTime";
    public static final String F_COUNT = "count";
    public static final String F_RESETS = "resets";
    public static final String F_ENCRYPTED = "encrypted";

    protected static final int STORE_BATCH = 1000;
    protected static final int READ_BATCH = 2000;
    protected static final long H = DataAggregationClock.HOUR_MS;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DataConfig dataConfig;

    @Override
    public DataCollection getCollection() {
        return DataCollection.COUNTER;
    }

    @Override
    public boolean isParallelizable() {
        return false;
    }

    @Override
    public long aggregate(DataAggregationContext ctx) throws ITParseException {
        return ( ctx.getPeriod() == DataAggregationPeriod.HOUR ) ? aggregateHour(ctx) : aggregateDay(ctx);
    }

    // ==========================
    // Hourly aggregation

    /**
     * State of one device field during the hourly aggregation
     */
    protected static class CounterState {
        protected final String deviceId;
        protected final String name;
        protected boolean encrypted;
        protected Device device;            // with its key, only for the encrypted fields
        protected boolean skip;             // values can't be decrypted
        protected DataCounterAccumulator acc;

        protected CounterState(String deviceId, String name) {
            this.deviceId = deviceId;
            this.name = name;
        }

        protected boolean is(DataRawValue v) {
            return deviceId.equals(v.getDeviceId()) && name.equals(v.getName());
        }
    }

    /**
     * Aggregate one local hour: stream the raw values sorted by device field and time, one state in memory at a time
     * @param ctx - job context
     * @return number of aggregated values stored
     * @throws ITParseException - read or store failure, stop requested
     */
    protected long aggregateHour(DataAggregationContext ctx) throws ITParseException {
        // Last value of each counter in the previous hour: start of the increase of this hour
        HashMap<String, DataAggregatedValue> previous = new HashMap<>();
        ctx.getTarget().forEach(DataCollection.COUNTER, DataAggregationPeriod.HOUR, ctx.getFromMs() - H, ctx.getFromMs(),
                v -> previous.put(key(v.getDeviceId(), v.getName()), v));

        // Local hour of the devices on aggregationTime, real time window for the bucket selection
        MongoCollection<Document> raw = mongoTemplate.getCollection(DataCollection.COUNTER.getCollectionName());
        Bson filter = Filters.and(
                Filters.gte(DataRawValue.F_AGGREGATION_TIME, new Date(ctx.getFromMs())),
                Filters.lt(DataRawValue.F_AGGREGATION_TIME, new Date(ctx.getToMs())),
                Filters.gte(DataRawValue.F_TIME, new Date(ctx.getRawFromMs())),
                Filters.lt(DataRawValue.F_TIME, new Date(ctx.getRawToMs()))
        );

        ArrayList<DataAggregatedValue> out = new ArrayList<>();
        long stored = 0;
        CounterState cur = null;
        try ( MongoCursor<Document> c = raw.find(filter)
                .projection(rawProjection())
                .sort(Sorts.ascending(DataRawValue.F_META_DEVICE_ID, DataRawValue.F_META_NAME, DataRawValue.F_TIME))
                .allowDiskUse(true)
                .batchSize(READ_BATCH)
                .iterator() ) {
            while ( c.hasNext() ) {
                DataRawValue rv = DataRawValue.fromDocument(c.next());
                if ( rv == null || rv.getDeviceId() == null || rv.getName() == null ) continue;
                if ( cur == null || !cur.is(rv) ) {
                    // Next device field: the previous one is complete
                    if ( cur != null ) stored += flushHour(ctx, cur, out, false);
                    if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
                    cur = startCounter(ctx, rv, previous.remove(key(rv.getDeviceId(), rv.getName())));
                }
                if ( cur.skip ) continue;
                cur.acc.add(rv.getTimeMs(), valueOf(cur, rv));
            }
        } catch (MongoException x) {
            log.error("[data] Counter values of {} can't be read: {}", label(ctx), x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-source-read-failed");
        }
        if ( cur != null ) stored += flushHour(ctx, cur, out, false);
        stored += store(ctx, out, true);
        log.debug("[data] Counter hour {}: {} counters aggregated", label(ctx), stored);
        return stored;
    }

    /**
     * Create the state of a counter with its start value
     * @param ctx - job context
     * @param first - first raw value of the counter in the hour
     * @param prev - aggregate of the counter in the previous hour, null when none
     * @return the state
     */
    protected CounterState startCounter(DataAggregationContext ctx, DataRawValue first, DataAggregatedValue prev) {
        CounterState st = new CounterState(first.getDeviceId(), first.getName());
        st.encrypted = first.isEncrypted();

        // Start value: last value of the previous hour, otherwise the last raw value before the hour
        Object start = null;
        boolean startEncrypted = false;
        if ( prev != null && prev.getValues().get(F_LAST) != null ) {
            start = prev.getValues().get(F_LAST);
            startEncrypted = Boolean.TRUE.equals(prev.getValues().get(F_ENCRYPTED));
        } else {
            DataRawValue before = findLastBefore(ctx, st.deviceId, st.name);
            if ( before != null ) {
                start = before.getValue();
                startEncrypted = before.isEncrypted();
            }
        }

        if ( st.encrypted || startEncrypted ) {
            st.device = dataStoreService.getKeyedDevice(st.deviceId);
            if ( st.device == null ) {
                // Device removed or without key: its encrypted values can't be aggregated
                log.warn("[data] Encrypted counter {} of device {} not aggregated, device or key missing", st.name, st.deviceId);
                st.skip = true;
                return st;
            }
        }
        BigDecimal baseline = ( start != null ) ? decimal(st, start, startEncrypted) : null;
        st.acc = new DataCounterAccumulator(baseline);
        return st;
    }

    /**
     * Last raw value of a counter before the hour, within the lookback window (index device, name, time)
     * @param ctx - job context
     * @param deviceId - device
     * @param name - field name
     * @return the value, null when none
     */
    protected DataRawValue findLastBefore(DataAggregationContext ctx, String deviceId, String name) {
        long lookback = Math.max(0, dataConfig.getDataAggrCounterLookbackHours()) * H;
        if ( lookback == 0 ) return null;
        Bson f = Filters.and(
                Filters.eq(DataRawValue.F_META_DEVICE_ID, deviceId),
                Filters.eq(DataRawValue.F_META_NAME, name),
                Filters.gte(DataRawValue.F_TIME, new Date(ctx.getRawFromMs() - lookback)),
                Filters.lt(DataRawValue.F_TIME, new Date(ctx.getFromMs() + DataAggregationClock.MAX_BEHIND_MS)),
                Filters.lt(DataRawValue.F_AGGREGATION_TIME, new Date(ctx.getFromMs()))
        );
        Document d = mongoTemplate.getCollection(DataCollection.COUNTER.getCollectionName())
                .find(f).projection(rawProjection()).sort(Sorts.descending(DataRawValue.F_TIME)).limit(1).first();
        return DataRawValue.fromDocument(d);
    }

    /**
     * Build the hourly aggregate of a counter and store the values by batch
     * @return number of values stored by this call
     */
    protected int flushHour(DataAggregationContext ctx, CounterState st, ArrayList<DataAggregatedValue> out, boolean force) throws ITParseException {
        if ( !st.skip && st.acc != null && st.acc.getCount() > 0 ) {
            out.add(result(ctx, st.deviceId, st.name, st.encrypted ? st.device : null, st.acc.getIncrease(), st.acc.getLast(),
                    st.acc.isIntegral(), st.acc.getLastTimeMs(), st.acc.getCount(), st.acc.getResets()));
        }
        return store(ctx, out, force);
    }

    // ==========================
    // Daily aggregation

    /**
     * Sum of the hourly aggregates of a counter over the day
     */
    protected static class DayState {
        protected final String deviceId;
        protected final String name;
        protected boolean encrypted;
        protected boolean skip;
        protected Device device;
        protected BigDecimal increase = BigDecimal.ZERO;
        protected boolean integral = true;
        protected Object last;              // stored value (encrypted or not) of the latest hour
        protected long lastHourMs = Long.MIN_VALUE;
        protected long lastTimeMs = 0;
        protected long count = 0;
        protected long resets = 0;

        protected DayState(String deviceId, String name) {
            this.deviceId = deviceId;
            this.name = name;
        }
    }

    /**
     * Aggregate one local day from the hourly aggregates of its 24 hours (all aggregated when the day job runs)
     * @param ctx - job context
     * @return number of aggregated values stored
     * @throws ITParseException - read or store failure, stop requested
     */
    protected long aggregateDay(DataAggregationContext ctx) throws ITParseException {
        HashMap<String, DayState> states = new HashMap<>();
        ctx.getTarget().forEach(DataCollection.COUNTER, DataAggregationPeriod.HOUR, ctx.getFromMs(), ctx.getToMs(), v -> {
            DayState st = states.computeIfAbsent(key(v.getDeviceId(), v.getName()), k -> new DayState(v.getDeviceId(), v.getName()));
            addHour(st, v);
        });

        ArrayList<DataAggregatedValue> out = new ArrayList<>();
        long stored = 0;
        for ( DayState st : states.values() ) {
            if ( ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
            if ( st.skip || st.count == 0 ) continue;
            BigDecimal last = ( st.last != null ) ? decimal(st.device, st.last, st.encrypted, st.deviceId, st.name) : null;
            out.add(result(ctx, st.deviceId, st.name, st.encrypted ? st.device : null, st.increase, last,
                    st.integral && ( last == null || DataCounterAccumulator.isIntegral(last) ), st.lastTimeMs, st.count, st.resets));
            stored += store(ctx, out, false);
        }
        stored += store(ctx, out, true);
        log.debug("[data] Counter day {}: {} counters aggregated", label(ctx), stored);
        return stored;
    }

    /**
     * Add an hourly aggregate to the day of its counter
     * @param st - day state
     * @param v - hourly aggregate
     */
    protected void addHour(DayState st, DataAggregatedValue v) {
        if ( st.skip ) return;
        Map<String, Object> m = v.getValues();
        boolean enc = Boolean.TRUE.equals(m.get(F_ENCRYPTED));
        if ( enc && st.device == null ) {
            st.device = dataStoreService.getKeyedDevice(st.deviceId);
            if ( st.device == null ) {
                log.warn("[data] Encrypted counter {} of device {} not aggregated, device or key missing", st.name, st.deviceId);
                st.skip = true;
                return;
            }
        }
        st.encrypted |= enc;
        BigDecimal inc = decimal(st.device, m.get(F_INCREASE), enc, st.deviceId, st.name);
        if ( inc == null ) return;
        st.increase = st.increase.add(inc);
        if ( !DataCounterAccumulator.isIntegral(inc) ) st.integral = false;
        st.count += asLong(m.get(F_COUNT));
        st.resets += asLong(m.get(F_RESETS));
        if ( v.getTimeMs() > st.lastHourMs ) {
            // Value at the end of the day: last value of its latest hour
            st.lastHourMs = v.getTimeMs();
            st.last = m.get(F_LAST);
            if ( m.get(F_LAST_TIME) instanceof Date d ) st.lastTimeMs = d.getTime();
        }
    }

    // ==========================
    // Tools

    /**
     * Build an aggregated value, encrypted with the device key when the counter is encrypted
     */
    protected DataAggregatedValue result(DataAggregationContext ctx, String deviceId, String name, Device encryptWith,
                                         BigDecimal increase, BigDecimal last, boolean integral, long lastTimeMs, long count, long resets)
            throws ITParseException {
        Object inc = DataCounterAccumulator.toStored(increase, integral);
        Object lst = DataCounterAccumulator.toStored(last, integral);
        DataAggregatedValue v = DataAggregatedValue.of(deviceId, name, ctx.getFromMs());
        if ( encryptWith != null ) {
            // The aggregates of an encrypted field are never stored in clear
            v.with(F_INCREASE, dataStoreService.encryptScalar(encryptWith, inc))
             .with(F_LAST, ( lst != null ) ? dataStoreService.encryptScalar(encryptWith, lst) : null)
             .with(F_ENCRYPTED, true);
        } else {
            v.with(F_INCREASE, inc).with(F_LAST, lst);
        }
        return v.with(F_LAST_TIME, new Date(lastTimeMs)).with(F_COUNT, count).with(F_RESETS, resets);
    }

    /**
     * Store the pending values when the batch is full (or always when forced)
     * @return number of values stored
     */
    protected int store(DataAggregationContext ctx, ArrayList<DataAggregatedValue> out, boolean force) throws ITParseException {
        if ( out.isEmpty() || ( !force && out.size() < STORE_BATCH ) ) return 0;
        int n = ctx.getTarget().store(DataCollection.COUNTER, ctx.getPeriod(), out);
        out.clear();
        return n;
    }

    /**
     * Numeric value of a raw value of a counter, decrypted when needed
     */
    protected BigDecimal valueOf(CounterState st, DataRawValue rv) {
        BigDecimal v = decimal(st, rv.getValue(), rv.isEncrypted());
        if ( v == null ) log.debug("[data] Counter {} of device {}: value ignored, not a number", st.name, st.deviceId);
        return v;
    }

    protected BigDecimal decimal(CounterState st, Object stored, boolean encrypted) {
        return decimal(st.device, stored, encrypted, st.deviceId, st.name);
    }

    protected BigDecimal decimal(Device device, Object stored, boolean encrypted, String deviceId, String name) {
        if ( stored == null ) return null;
        if ( !encrypted ) return DataCounterAccumulator.toDecimal(stored);
        if ( device == null ) {
            log.warn("[data] Encrypted counter {} of device {} can't be decrypted, no key", name, deviceId);
            return null;
        }
        return DataCounterAccumulator.toDecimal(dataStoreService.decryptToString(device, stored));
    }

    protected static long asLong(Object o) {
        return ( o instanceof Number n ) ? n.longValue() : 0;
    }

    protected static String key(String deviceId, String name) {
        return deviceId + "\u0000" + name;
    }

    protected static Bson rawProjection() {
        return Projections.include(DataRawValue.F_META, DataRawValue.F_TIME, DataRawValue.F_AGGREGATION_TIME,
                DataRawValue.F_VALUE, DataRawValue.F_ENCRYPTED_VALUE);
    }

    protected static String label(DataAggregationContext ctx) {
        return new Date(ctx.getFromMs()).toInstant().toString();
    }
}
