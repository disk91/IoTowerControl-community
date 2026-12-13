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
package com.disk91.data.services;

import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.aggregators.*;
import com.disk91.data.api.interfaces.DataPointResponseItf;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Read the aggregated values (hourly / daily) of fields of a device over a period, for the data query API.
 *
 * Per collection (aggregation method), in parallel:
 * - the aggregates of the periods already aggregated: files of the archived months, then MongoDB (recent months);
 * - the periods not yet aggregated (after the position of the collection, the last ~48 hours by default) are computed
 *   on the fly from the non aggregated values, with the accumulators of the aggregators (same results), up to
 *   data.query.live.max.hours before now: they are provisional;
 * - each aggregate is decrypted and converted into points according to the aggregation of the field.
 *
 * The periods are aligned on the aggregation time (local hours / days of the device); the points carry the real UTC
 * start of their period.
 */
@Service
public class DataAggregatedQueryService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DataFileStore dataFileStore;

    @Autowired
    protected DataAggregationService dataAggregationService;

    @Autowired
    protected MongoTemplate mongoTemplate;

    /**
     * Points of the requested fields
     * @param points - points per field name, oldest first
     * @param provisionalFromMs - real time from which the points are computed on the fly, null when none
     * @param partial - periods without aggregate too old to be computed on the fly
     */
    public record Result(Map<String, List<DataPointResponseItf>> points, Long provisionalFromMs, boolean partial) {}

    /** Result of one collection */
    protected record Part(Map<String, List<DataPointResponseItf>> points, Long provisionalFromMs, boolean partial) {}

    /**
     * Read the aggregated values of fields of a device
     * @param d - device (rights checked by the caller)
     * @param family - family of the device
     * @param fields - requested fields of the family
     * @param period - HOUR or DAY
     * @param fromMs - start of the period (real time, included)
     * @param toMs - end of the period (real time, included)
     * @param nowMs - current time
     * @return the points per field
     */
    public Result read(Device d, DeviceFamily family, List<DevFamilyField> fields, DataAggregationPeriod period, long fromMs, long toMs, long nowMs) {
        return read(d, family, fields, period, fromMs, toMs, nowMs, false);
    }

    /**
     * Compute the aggregated values of fields of a device from the non aggregated values only, whatever the stored
     * aggregates (control of the on the fly computation, the stored aggregate of the period before the first one is
     * still used as start of the increases)
     * @param d - device
     * @param family - family of the device, null when the fields are given without family
     * @param fields - fields
     * @param period - HOUR or DAY
     * @param fromMs - start of the period (real time, included)
     * @param toMs - end of the period (real time, included)
     * @return the points per field, all provisional
     */
    public Result readLive(Device d, DeviceFamily family, List<DevFamilyField> fields, DataAggregationPeriod period, long fromMs, long toMs) {
        return read(d, family, fields, period, fromMs, toMs, toMs, true);
    }

    protected Result read(Device d, DeviceFamily family, List<DevFamilyField> fields, DataAggregationPeriod period, long fromMs, long toMs,
                          long nowMs, boolean forceLive) {
        String tz = d.getTimezone();
        long aFrom = DataAggregationClock.floor(Device.toAggregationTimeMs(fromMs, tz), period);
        long aTo = Device.toAggregationTimeMs(toMs, tz);
        List<DevFamilyField> struct = ( family != null && family.getDataStruct() != null ) ? family.getDataStruct() : List.of();

        // Fields per collection, the fields never aggregated are skipped
        LinkedHashMap<DataCollection, List<DevFamilyField>> byCollection = new LinkedHashMap<>();
        for ( DevFamilyField f : fields ) {
            DataCollection c = DataCollection.fromAggregation(f.getAggregation());
            if ( c == DataCollection.NONE ) continue;
            byCollection.computeIfAbsent(c, k -> new ArrayList<>()).add(f);
        }

        HashMap<String, List<DataPointResponseItf>> points = new HashMap<>();
        Long provisional = null;
        boolean partial = false;
        try ( ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor() ) {
            ArrayList<Future<Part>> futures = new ArrayList<>();
            for ( Map.Entry<DataCollection, List<DevFamilyField>> e : byCollection.entrySet() ) {
                futures.add(ex.submit(() -> readCollection(d, struct, e.getKey(), e.getValue(), period, aFrom, aTo, toMs, nowMs, forceLive)));
            }
            for ( Future<Part> fu : futures ) {
                Part p = fu.get();
                points.putAll(p.points());
                if ( p.provisionalFromMs() != null ) provisional = ( provisional == null ) ? p.provisionalFromMs() : Math.min(provisional, p.provisionalFromMs());
                partial |= p.partial();
            }
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            log.error("[data] Aggregated values reading of device {} interrupted", d.getId());
        } catch (ExecutionException x) {
            log.error("[data] Aggregated values of device {} can't be read: {}", d.getId(), ( x.getCause() != null ) ? x.getCause().getClass().getSimpleName() : "unknown");
        }
        for ( List<DataPointResponseItf> l : points.values() ) l.sort(Comparator.comparingLong(DataPointResponseItf::getT));
        return new Result(points, provisional, partial);
    }

    // ==========================
    // One collection

    /**
     * Read the aggregates of one collection: stored ones, then the periods not yet aggregated computed on the fly
     */
    protected Part readCollection(Device d, List<DevFamilyField> struct, DataCollection c, List<DevFamilyField> requested,
                                  DataAggregationPeriod period, long aFrom, long aTo, long toMs, long nowMs, boolean forceLive) throws ITParseException {
        String tz = d.getTimezone();
        long dur = period.getDurationMs();
        HashMap<String, DevFamilyField> byName = new HashMap<>();
        for ( DevFamilyField f : struct ) if ( f != null && f.getName() != null ) byName.put(f.getName(), f);
        HashMap<String, DevFamilyField> wanted = new HashMap<>();
        for ( DevFamilyField f : requested ) {
            wanted.put(f.getName(), f);
            byName.put(f.getName(), f);
        }

        // Compact positions: the summary is stored under the latitude, the longitude / accuracy need it
        List<DataCompactAggregator.PositionSpec> specs = new ArrayList<>();
        LinkedHashSet<String> names = new LinkedHashSet<>(wanted.keySet());
        if ( c == DataCollection.COMPACT ) {
            for ( DataCompactAggregator.PositionSpec s : DataCompactAggregator.pairPositions(struct) ) {
                if ( !wanted.containsKey(s.lat()) && !wanted.containsKey(s.lon()) && ( s.acc() == null || !wanted.containsKey(s.acc()) ) ) continue;
                specs.add(s);
                names.add(s.lat());
                names.add(s.lon());
                if ( s.acc() != null ) names.add(s.acc());
            }
        }

        // Periods computed on the fly: after the position, not older than the live window
        long position = forceLive ? aFrom - dur : dataAggregationService.readPosition(period, c);
        long liveFrom = ( position < 0 ) ? aFrom : Math.max(aFrom, position + dur);
        long liveCap = DataAggregationClock.floor(Device.toAggregationTimeMs(nowMs, tz) - Math.max(0, dataConfig.getDataQueryLiveMaxHours()) * DataAggregationClock.HOUR_MS, period);
        boolean partial = false;
        if ( !forceLive && liveFrom < liveCap ) {
            partial = liveFrom <= aTo && position + dur < Math.min(liveCap, aTo + 1);
            liveFrom = liveCap;
        }

        // Stored aggregates before the live periods: files (archived months) then MongoDB
        long storedTo = Math.min(aTo, liveFrom - 1);
        TreeMap<String, TreeMap<Long, DataAggregatedValue>> stored = new TreeMap<>();
        if ( storedTo >= aFrom - dur ) {
            // One more period before: start of the increase of the first live period
            readStored(d.getId(), c, period, names, aFrom - dur, storedTo, stored);
        }

        // Periods not yet aggregated
        TreeMap<String, TreeMap<Long, DataAggregatedValue>> live = new TreeMap<>();
        Long provisional = null;
        if ( liveFrom <= aTo ) {
            provisional = DataAggregationClock.realTimeMs(liveFrom, tz);
            partial |= computeLive(d, c, period, names, byName, specs, stored, liveFrom, aTo, toMs, live);
        }

        // Points of the requested fields
        HashMap<String, List<DataPointResponseItf>> out = new HashMap<>();
        for ( String n : wanted.keySet() ) out.put(n, new ArrayList<>());
        for ( TreeMap<String, TreeMap<Long, DataAggregatedValue>> src : List.of(stored, live) ) {
            boolean clear = ( src == live );
            for ( TreeMap<Long, DataAggregatedValue> series : src.values() ) {
                for ( DataAggregatedValue v : series.values() ) {
                    if ( v.getTimeMs() < aFrom || v.getTimeMs() > aTo ) continue;
                    Map<String, Object> values = clear ? v.getValues() : clearValues(d, c, v, byName);
                    if ( values == null ) continue;
                    toPoints(c, v.getName(), v.getTimeMs(), values, wanted, period, tz, out);
                }
            }
        }
        return new Part(out, provisional, partial);
    }

    /**
     * Read the stored aggregates of a device: files of the months covered, then MongoDB (MongoDB wins: a month being
     * exported is in both)
     */
    protected void readStored(String deviceId, DataCollection c, DataAggregationPeriod period, Set<String> names, long aFrom, long aTo,
                              TreeMap<String, TreeMap<Long, DataAggregatedValue>> out) throws ITParseException {
        for ( YearMonth m = DataFileStore.monthOf(aFrom) ; !m.isAfter(DataFileStore.monthOf(aTo)) ; m = m.plusMonths(1) ) {
            dataFileStore.read(deviceId, c, period, m, v -> {
                if ( names.contains(v.getName()) && v.getTimeMs() >= aFrom && v.getTimeMs() <= aTo ) {
                    out.computeIfAbsent(v.getName(), k -> new TreeMap<>()).put(v.getTimeMs(), v);
                }
            });
        }
        // Index / shard key { meta.deviceId, meta.name, time }
        try ( MongoCursor<Document> cur = mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, period)).find(Filters.and(
                Filters.eq(DataRawValue.F_META_DEVICE_ID, deviceId),
                Filters.in(DataRawValue.F_META_NAME, names),
                Filters.gte(DataRawValue.F_TIME, new Date(aFrom)),
                Filters.lte(DataRawValue.F_TIME, new Date(aTo)))).iterator() ) {
            while ( cur.hasNext() ) {
                DataAggregatedValue v = DataAggregationMongoTarget.toValue(cur.next());
                if ( v != null ) out.computeIfAbsent(v.getName(), k -> new TreeMap<>()).put(v.getTimeMs(), v);
            }
        }
    }

    // ==========================
    // On the fly aggregation

    /**
     * Compute the aggregates of the periods not yet aggregated from the non aggregated values, in clear, with the same
     * rules as the aggregators
     * @return true when the values to read were limited (some periods incomplete)
     */
    protected boolean computeLive(Device d, DataCollection c, DataAggregationPeriod period, Set<String> names, Map<String, DevFamilyField> byName,
                                  List<DataCompactAggregator.PositionSpec> specs, TreeMap<String, TreeMap<Long, DataAggregatedValue>> stored,
                                  long liveFrom, long aTo, long toMs, TreeMap<String, TreeMap<Long, DataAggregatedValue>> out) {
        String tz = d.getTimezone();
        long dur = period.getDurationMs();
        HashMap<String, DeviceFamilyFieldType> types = new HashMap<>();
        for ( String n : names ) {
            DevFamilyField f = byName.get(n);
            types.put(n, ( f != null && f.getType() != null ) ? f.getType() : DeviceFamilyFieldType.STRING);
        }
        // The previous period gives the start of the increases, one hour more for the daylight saving time
        long rawFrom = DataAggregationClock.realTimeMs(liveFrom - dur, tz) - DataAggregationClock.HOUR_MS;
        int max = dataConfig.getDataStoreReadMaxValues();
        List<DataStoreValue> values = dataStoreService.readValues(d, types, aggregationOf(c), Math.max(0, rawFrom), toMs, false, max + 1);
        boolean limited = values.size() > max;

        // Values per field and period, last value before the live periods
        HashMap<String, TreeMap<Long, List<DataStoreValue>>> buckets = new HashMap<>();
        HashMap<String, Object> before = new HashMap<>();
        for ( DataStoreValue v : values ) {
            if ( v.getAggregationTimeMs() < liveFrom ) {
                before.put(v.getName(), v.getValue());
                continue;
            }
            if ( v.getAggregationTimeMs() > aTo ) continue;
            buckets.computeIfAbsent(v.getName(), k -> new TreeMap<>())
                    .computeIfAbsent(DataAggregationClock.floor(v.getAggregationTimeMs(), period), k -> new ArrayList<>()).add(v);
        }

        boolean hour = ( period == DataAggregationPeriod.HOUR );
        if ( c == DataCollection.COMPACT ) {
            for ( DataCompactAggregator.PositionSpec s : specs ) {
                livePositions(d.getId(), s, buckets, hour, out);
                buckets.remove(s.lat());
                buckets.remove(s.lon());
                if ( s.acc() != null ) buckets.remove(s.acc());
            }
        }
        for ( Map.Entry<String, TreeMap<Long, List<DataStoreValue>>> e : buckets.entrySet() ) {
            String name = e.getKey();
            // Start of the increases: last aggregate before the live periods, otherwise the last value before
            BigDecimal prev = null;
            if ( c == DataCollection.FIRST_LAST || c == DataCollection.COUNTER ) {
                TreeMap<Long, DataAggregatedValue> s = stored.get(name);
                Map.Entry<Long, DataAggregatedValue> last = ( s != null ) ? s.lowerEntry(liveFrom) : null;
                if ( last != null ) {
                    Map<String, Object> cv = clearValues(d, c, last.getValue(), byName);
                    if ( cv != null ) prev = number(cv.get("last"));
                }
                if ( prev == null ) prev = number(before.get(name));
            }
            for ( Map.Entry<Long, List<DataStoreValue>> b : e.getValue().entrySet() ) {
                DataAggregatedValue v = DataAggregatedValue.of(d.getId(), name, b.getKey());
                List<DataStoreValue> l = b.getValue();
                switch ( c ) {
                    case CALCULATION -> {
                        DataCalcAccumulator a = new DataCalcAccumulator();
                        for ( DataStoreValue x : l ) a.add(number(x.getValue()));
                        if ( a.getCount() == 0 ) continue;
                        v.with(DataCalcAggregator.F_COUNT, a.getCount())
                                .with(DataCalcAggregator.F_SUM, DataCounterAccumulator.toStored(a.getSum(), a.isIntegral()))
                                .with(DataCalcAggregator.F_MIN, DataCounterAccumulator.toStored(a.getMin(), a.isIntegral()))
                                .with(DataCalcAggregator.F_MAX, DataCounterAccumulator.toStored(a.getMax(), a.isIntegral()))
                                .with(DataCalcAggregator.F_AVG, a.getAvg().doubleValue());
                    }
                    case COUNT -> v.with(DataCountAggregator.F_COUNT, (long) l.size());
                    case COUNT_DISTINCT -> {
                        DataDistinctAccumulator a = new DataDistinctAccumulator(dataConfig.getDataAggrDistinctMaxValues());
                        for ( DataStoreValue x : l ) a.add(String.valueOf(x.getValue()));
                        v.with(DataCountDistinctAggregator.F_DISTINCT, a.getDistinct()).with(DataCountDistinctAggregator.F_COUNT, a.getCount());
                        if ( a.isCapped() ) v.with(DataCountDistinctAggregator.F_CAPPED, true);
                    }
                    case FIRST_LAST -> {
                        DataFirstLastAccumulator a = new DataFirstLastAccumulator();
                        for ( DataStoreValue x : l ) a.add(x.getTimeMs(), x.getValue());
                        v.with(DataFirstLastAggregator.F_FIRST, a.getFirst()).with(DataFirstLastAggregator.F_LAST, a.getLast())
                                .with(DataFirstLastAggregator.F_COUNT, a.getCount());
                        BigDecimal last = ( a.getLast() instanceof Number ) ? number(a.getLast()) : null;
                        if ( last != null ) {
                            BigDecimal start = ( prev != null ) ? prev : number(a.getFirst());
                            if ( start != null ) {
                                v.with(DataFirstLastAggregator.F_INCREASE, DataCounterAccumulator.toStored(last.subtract(start),
                                        DataCounterAccumulator.isIntegral(last) && DataCounterAccumulator.isIntegral(start)));
                            }
                            prev = last;
                        }
                    }
                    case COUNTER -> {
                        DataCounterAccumulator a = new DataCounterAccumulator(prev);
                        for ( DataStoreValue x : l ) {
                            BigDecimal n = number(x.getValue());
                            if ( n != null ) a.add(x.getTimeMs(), n);
                        }
                        if ( a.getCount() == 0 ) continue;
                        v.with(DataCounterAggregator.F_INCREASE, DataCounterAccumulator.toStored(a.getIncrease(), a.isIntegral()))
                                .with(DataCounterAggregator.F_LAST, DataCounterAccumulator.toStored(a.getLast(), a.isIntegral()))
                                .with(DataCounterAggregator.F_COUNT, a.getCount())
                                .with(DataCounterAggregator.F_RESETS, a.getResets());
                        prev = a.getLast();
                    }
                    case COMPACT -> {
                        ArrayList<DataCompactValues.Point> pts = new ArrayList<>(l.size());
                        for ( DataStoreValue x : l ) pts.add(new DataCompactValues.Point(x.getTimeMs(), x.getAggregationTimeMs(), String.valueOf(x.getValue()), x.getValue()));
                        Document r = DataCompactValues.build(pts, b.getKey(), b.getKey() + dur,
                                Math.max(1, dataConfig.getDataAggrCompactSilenceMinutes()) * 60_000L,
                                hour ? dataConfig.getDataAggrCompactMaxSegmentsHour() : dataConfig.getDataAggrCompactMaxSegmentsDay());
                        if ( r == null ) continue;
                        v.with(DataCompactAggregator.F_KIND, DataCompactAggregator.KIND_VALUES);
                        for ( Map.Entry<String, Object> x : r.entrySet() ) v.with(x.getKey(), x.getValue());
                    }
                    default -> {
                        continue;
                    }
                }
                out.computeIfAbsent(name, k -> new TreeMap<>()).put(b.getKey(), v);
            }
        }
        return limited;
    }

    /**
     * Position summaries of the live periods: latitude, longitude and accuracy of the same frame joined
     */
    protected void livePositions(String deviceId, DataCompactAggregator.PositionSpec s, Map<String, TreeMap<Long, List<DataStoreValue>>> buckets,
                                 boolean hour, TreeMap<String, TreeMap<Long, DataAggregatedValue>> out) {
        TreeMap<Long, List<DataStoreValue>> lat = buckets.get(s.lat());
        TreeMap<Long, List<DataStoreValue>> lon = buckets.get(s.lon());
        if ( lat == null || lon == null ) return;
        TreeMap<Long, List<DataStoreValue>> acc = ( s.acc() != null ) ? buckets.get(s.acc()) : null;
        for ( Map.Entry<Long, List<DataStoreValue>> b : lat.entrySet() ) {
            HashMap<Long, Object> lonAt = new HashMap<>();
            for ( DataStoreValue x : lon.getOrDefault(b.getKey(), List.of()) ) lonAt.putIfAbsent(x.getTimeMs(), x.getValue());
            HashMap<Long, Object> accAt = new HashMap<>();
            if ( acc != null ) for ( DataStoreValue x : acc.getOrDefault(b.getKey(), List.of()) ) accAt.putIfAbsent(x.getTimeMs(), x.getValue());
            ArrayList<DataCompactPosition.GeoPoint> pts = new ArrayList<>();
            for ( DataStoreValue la : b.getValue() ) {
                BigDecimal y = number(la.getValue()), x = number(lonAt.get(la.getTimeMs()));
                if ( y == null || x == null ) continue;
                BigDecimal a = number(accAt.get(la.getTimeMs()));
                pts.add(new DataCompactPosition.GeoPoint(la.getTimeMs(), y.doubleValue(), x.doubleValue(), ( a != null ) ? a.doubleValue() : null));
            }
            Document pos = DataCompactPosition.build(pts, Math.max(1, dataConfig.getDataAggrCompactStillRadiusM()),
                    hour ? dataConfig.getDataAggrCompactTrackPointsHour() : dataConfig.getDataAggrCompactTrackPointsDay());
            if ( pos == null ) continue;
            DataAggregatedValue v = DataAggregatedValue.of(deviceId, s.lat(), b.getKey())
                    .with(DataCompactAggregator.F_KIND, DataCompactAggregator.KIND_POSITION)
                    .with(DataCompactAggregator.F_LON_NAME, s.lon())
                    .with(DataCompactAggregator.F_COUNT, pos.get(DataCompactPosition.F_COUNT))
                    .with(DataCompactAggregator.F_POSITION, pos);
            if ( s.acc() != null ) v.with(DataCompactAggregator.F_ACC_NAME, s.acc());
            out.computeIfAbsent(s.lat(), k -> new TreeMap<>()).put(b.getKey(), v);
        }
    }

    // ==========================
    // Decryption

    /**
     * Results of a stored aggregate in clear: the encrypted results are decrypted with the device key
     * @return the clear results, null when they can't be decrypted
     */
    protected Map<String, Object> clearValues(Device d, DataCollection c, DataAggregatedValue v, Map<String, DevFamilyField> byName) {
        Map<String, Object> s = v.getValues();
        if ( !Boolean.TRUE.equals(s.get(DataAbstractAggregator.F_ENCRYPTED)) ) return s;
        if ( !d.hasDataEncryptionKey() ) d = dataStoreService.getKeyedDevice(d.getId());
        if ( d == null ) return null;
        DevFamilyField f = byName.get(v.getName());
        DeviceFamilyFieldType type = ( f != null && f.getType() != null ) ? f.getType() : DeviceFamilyFieldType.STRING;
        HashMap<String, Object> r = new HashMap<>(s);
        switch ( c ) {
            case CALCULATION -> {
                for ( String k : List.of(DataCalcAggregator.F_SUM, DataCalcAggregator.F_MIN, DataCalcAggregator.F_MAX, DataCalcAggregator.F_AVG) ) r.put(k, decryptNumber(d, s.get(k)));
            }
            case FIRST_LAST -> {
                r.put(DataFirstLastAggregator.F_FIRST, dataStoreService.decryptStored(d, s.get(DataFirstLastAggregator.F_FIRST), type));
                r.put(DataFirstLastAggregator.F_LAST, dataStoreService.decryptStored(d, s.get(DataFirstLastAggregator.F_LAST), type));
                r.put(DataFirstLastAggregator.F_INCREASE, decryptNumber(d, s.get(DataFirstLastAggregator.F_INCREASE)));
            }
            case COUNTER -> {
                r.put(DataCounterAggregator.F_INCREASE, decryptNumber(d, s.get(DataCounterAggregator.F_INCREASE)));
                r.put(DataCounterAggregator.F_LAST, decryptNumber(d, s.get(DataCounterAggregator.F_LAST)));
            }
            case COMPACT -> {
                if ( DataCompactAggregator.KIND_POSITION.equals(s.get(DataCompactAggregator.F_KIND)) ) {
                    String json = dataStoreService.decryptToString(d, s.get(DataCompactAggregator.F_POSITION));
                    if ( json == null ) return null;
                    try {
                        r.put(DataCompactAggregator.F_POSITION, Document.parse(json));
                    } catch (RuntimeException x) {
                        log.warn("[data] Encrypted position of device {} can't be read", d.getId());
                        return null;
                    }
                } else {
                    r.put(DataCompactValues.F_LAST, dataStoreService.decryptStored(d, s.get(DataCompactValues.F_LAST), type));
                    for ( String k : List.of(DataCompactValues.F_SEGMENTS, DataCompactValues.F_SLOTS) ) {
                        if ( !( s.get(k) instanceof List<?> l ) ) continue;
                        ArrayList<Document> clear = new ArrayList<>(l.size());
                        for ( Object o : l ) {
                            if ( !( o instanceof Document seg ) ) continue;
                            Document cs = new Document(seg);
                            cs.put(DataCompactValues.S_VALUE, dataStoreService.decryptStored(d, seg.get(DataCompactValues.S_VALUE), type));
                            clear.add(cs);
                        }
                        r.put(k, clear);
                    }
                }
            }
            default -> {
                // count, count_distinct: never encrypted
            }
        }
        return r;
    }

    protected Object decryptNumber(Device d, Object stored) {
        if ( stored == null ) return null;
        BigDecimal b = number(dataStoreService.decryptToString(d, stored));
        return ( b == null ) ? null : DataCounterAccumulator.toStored(b, DataCounterAccumulator.isIntegral(b));
    }

    // ==========================
    // Points

    /**
     * Convert the clear results of a period into points of the requested fields, according to their aggregation
     */
    protected void toPoints(DataCollection c, String name, long periodMs, Map<String, Object> s, Map<String, DevFamilyField> wanted,
                            DataAggregationPeriod period, String tz, Map<String, List<DataPointResponseItf>> out) {
        long t = DataAggregationClock.realTimeMs(periodMs, tz);
        if ( c == DataCollection.COMPACT && DataCompactAggregator.KIND_POSITION.equals(s.get(DataCompactAggregator.F_KIND)) ) {
            positionPoints(name, t, s, wanted, out);
            return;
        }
        DevFamilyField f = wanted.get(name);
        if ( f == null ) return;
        List<DataPointResponseItf> l = out.get(name);
        DeviceFamilyAggregation agg = f.getAggregation();
        Long n = asLong(s.get("count"));
        switch ( c ) {
            case CALCULATION -> {
                Object v = switch ( agg ) {
                    case SUM -> s.get(DataCalcAggregator.F_SUM);
                    case MIN -> s.get(DataCalcAggregator.F_MIN);
                    case MAX -> s.get(DataCalcAggregator.F_MAX);
                    default -> s.get(DataCalcAggregator.F_AVG);
                };
                if ( v == null ) return;
                DataPointResponseItf p = point(t, v, n);
                if ( agg == DeviceFamilyAggregation.AVG_MIN_MAX ) {
                    p.setMin(s.get(DataCalcAggregator.F_MIN));
                    p.setMax(s.get(DataCalcAggregator.F_MAX));
                }
                l.add(p);
            }
            case COUNT -> {
                if ( n != null ) l.add(point(t, n, null));
            }
            case COUNT_DISTINCT -> {
                Long dn = asLong(s.get(DataCountDistinctAggregator.F_DISTINCT));
                if ( dn == null ) return;
                DataPointResponseItf p = point(t, dn, n);
                if ( Boolean.TRUE.equals(s.get(DataCountDistinctAggregator.F_CAPPED)) || Boolean.TRUE.equals(s.get(DataCountDistinctAggregator.F_PARTIAL)) ) p.setApprox(true);
                l.add(p);
            }
            case FIRST_LAST -> {
                Object v = switch ( agg ) {
                    case FIRST -> s.get(DataFirstLastAggregator.F_FIRST);
                    case INCREASE -> s.get(DataFirstLastAggregator.F_INCREASE);
                    default -> s.get(DataFirstLastAggregator.F_LAST);
                };
                if ( v != null ) l.add(point(t, v, n));
            }
            case COUNTER -> {
                Object v = s.get(DataCounterAggregator.F_INCREASE);
                if ( v != null ) l.add(point(t, v, n));
            }
            case COMPACT -> compactPoints(s, period, tz, l);
            default -> {
                // Never aggregated
            }
        }
    }

    /**
     * Segments of a compact value: one point per segment (t = first value, to = last value), or per slot (dominant
     * value, approx)
     */
    protected void compactPoints(Map<String, Object> s, DataAggregationPeriod period, String tz, List<DataPointResponseItf> l) {
        if ( DataCompactValues.MODE_SLOTS.equals(s.get(DataCompactValues.F_MODE)) && s.get(DataCompactValues.F_SLOTS) instanceof List<?> slots ) {
            long slotMs = Optional.ofNullable(asLong(s.get(DataCompactValues.F_SLOT_MS))).orElse(period.getDurationMs());
            for ( Object o : slots ) {
                if ( !( o instanceof Map<?, ?> slot ) || slot.get(DataCompactValues.S_VALUE) == null ) continue;
                Long st = asTime(slot.get(DataCompactValues.S_TIME));
                if ( st == null ) continue;
                long t = DataAggregationClock.realTimeMs(st, tz);
                DataPointResponseItf p = point(t, slot.get(DataCompactValues.S_VALUE), null);
                p.setTo(t + slotMs);
                p.setApprox(true);
                l.add(p);
            }
            return;
        }
        if ( !( s.get(DataCompactValues.F_SEGMENTS) instanceof List<?> segments ) ) return;
        for ( Object o : segments ) {
            if ( !( o instanceof Map<?, ?> seg ) || seg.get(DataCompactValues.S_VALUE) == null ) continue;
            Long from = asTime(seg.get(DataCompactValues.S_FROM));
            if ( from == null ) continue;
            DataPointResponseItf p = point(from, seg.get(DataCompactValues.S_VALUE), asLong(seg.get(DataCompactValues.S_COUNT)));
            p.setTo(asTime(seg.get(DataCompactValues.S_TO)));
            l.add(p);
        }
    }

    /**
     * Points of a position summary: the track for the latitude and longitude fields, the radius95 (meters) for the
     * accuracy field
     */
    protected void positionPoints(String latName, long t, Map<String, Object> s, Map<String, DevFamilyField> wanted, Map<String, List<DataPointResponseItf>> out) {
        Object pos = s.get(DataCompactAggregator.F_POSITION);
        if ( !( pos instanceof Map<?, ?> p ) ) return;
        String lonName = (String) s.get(DataCompactAggregator.F_LON_NAME);
        String accName = (String) s.get(DataCompactAggregator.F_ACC_NAME);
        if ( wanted.containsKey(latName) || ( lonName != null && wanted.containsKey(lonName) ) ) {
            if ( p.get(DataCompactPosition.F_TRACK) instanceof List<?> track ) {
                for ( Object o : track ) {
                    if ( !( o instanceof List<?> tp ) || tp.size() < 3 ) continue;
                    Long tt = asTime(tp.get(0));
                    if ( tt == null ) continue;
                    if ( wanted.containsKey(latName) ) out.get(latName).add(point(tt, tp.get(1), null));
                    if ( lonName != null && wanted.containsKey(lonName) ) out.get(lonName).add(point(tt, tp.get(2), null));
                }
            }
        }
        if ( accName != null && wanted.containsKey(accName) && p.get(DataCompactPosition.F_RADIUS95) != null ) {
            out.get(accName).add(point(t, p.get(DataCompactPosition.F_RADIUS95), asLong(p.get(DataCompactPosition.F_COUNT))));
        }
    }

    // ==========================
    // Tools

    protected static DataPointResponseItf point(long t, Object v, Long n) {
        DataPointResponseItf p = new DataPointResponseItf(t, v);
        p.setN(n);
        return p;
    }

    protected static BigDecimal number(Object v) {
        if ( v == null || v instanceof Boolean || v instanceof Collection<?> ) return null;
        return DataCounterAccumulator.toDecimal(v);
    }

    protected static Long asLong(Object o) {
        return ( o instanceof Number n ) ? n.longValue() : null;
    }

    protected static Long asTime(Object o) {
        if ( o instanceof Date d ) return d.getTime();
        if ( o instanceof Number n ) return n.longValue();
        return null;
    }

    /**
     * An aggregation stored in a collection, to read its non aggregated values only
     */
    protected static DeviceFamilyAggregation aggregationOf(DataCollection c) {
        return switch ( c ) {
            case CALCULATION -> DeviceFamilyAggregation.AVG_MIN_MAX;
            case COUNT -> DeviceFamilyAggregation.COUNT;
            case COUNT_DISTINCT -> DeviceFamilyAggregation.COUNT_DISTINCT;
            case FIRST_LAST -> DeviceFamilyAggregation.LAST;
            case COUNTER -> DeviceFamilyAggregation.COUNTER;
            case COMPACT -> DeviceFamilyAggregation.COMPACT;
            default -> DeviceFamilyAggregation.NONE;
        };
    }
}
