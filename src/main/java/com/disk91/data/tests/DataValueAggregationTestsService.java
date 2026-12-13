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
package com.disk91.data.tests;

import com.disk91.data.interfaces.DataAggregationClock;
import com.disk91.common.tools.Now;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.data.services.DataAggregatedQueryService;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.aggregators.DataAbstractAggregator;
import com.disk91.data.aggregators.DataCalcAggregator;
import com.disk91.data.aggregators.DataCountAggregator;
import com.disk91.data.aggregators.DataCountDistinctAggregator;
import com.disk91.data.aggregators.DataFirstLastAggregator;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataAggregationMongoTarget;
import com.disk91.data.services.DataAggregationService;
import com.disk91.data.services.DataStoreService;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.devices.services.DeviceCache;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * Functional tests of the value aggregations on stored values: statistics (count, sum, min, max, avg) of the
 * data_raw_calc collection, first / last / increase of the data_raw_first_last collection, counts of data_raw_count
 * and distinct counts of data_raw_count_distinct (day from the raw values, partial day), hourly and daily, devices
 * in shifted timezones (+5:30, -3:30), encrypted fields, texts and arrays, replay and stop. The values are stored in
 * 2001 to never mix with real data.
 */
@Service
public class DataValueAggregationTestsService {

    protected static final String TEST_DEVICE_NAME = "Test Device for Value Aggregation";
    protected static final List<DataCollection> TESTED = List.of(DataCollection.CALCULATION, DataCollection.FIRST_LAST,
            DataCollection.COUNT, DataCollection.COUNT_DISTINCT);
    protected static final long H = DataAggregationClock.HOUR_MS;
    protected static final long M = 60_000L;
    // Local hour 10:00 of 2001-03-10 (aggregation time)
    protected static final long H0 = Instant.parse("2001-03-10T10:00:00Z").toEpochMilli();
    protected static final long DAY = Instant.parse("2001-03-10T00:00:00Z").toEpochMilli();

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected DataCalcAggregator dataCalcAggregator;

    @Autowired
    protected DataFirstLastAggregator dataFirstLastAggregator;

    @Autowired
    protected DataCountAggregator dataCountAggregator;

    @Autowired
    protected DataCountDistinctAggregator dataCountDistinctAggregator;

    @Autowired
    protected DataAggregationService dataAggregationService;

    @Autowired
    protected DataAggregationMongoTarget dataAggregationMongoTarget;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataAggregatedQueryService dataAggregatedQueryService;

    /**
     * Remove the test devices, their raw values and their aggregates
     */
    public void cleanTests() {
        for ( Device d : devicesRepository.findAll() ) {
            if ( !TEST_DEVICE_NAME.equals(d.getName()) ) continue;
            Document f = new Document(DataRawValue.F_META_DEVICE_ID, d.getId());
            for ( DataCollection c : TESTED ) {
                mongoTemplate.getCollection(c.getCollectionName()).deleteMany(f);
                for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
                    mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p)).deleteMany(f);
                }
            }
            deviceCache.deleteDevice(d, DeviceHistoryReason.NO_REASON);
        }
    }

    /**
     * Run the value aggregation tests
     * @throws ITParseException - on the first failure
     */
    public void runTests() throws ITParseException {
        commonTestsService.info("[data] Value aggregations (calc, first / last, count, count distinct)");
        cleanTests();
        try {
            check(dataAggregationService.getAggregator(DataCollection.CALCULATION) instanceof DataCalcAggregator, "calc aggregator registered");
            check(dataAggregationService.getAggregator(DataCollection.FIRST_LAST) instanceof DataFirstLastAggregator, "first / last aggregator registered");
            check(dataAggregationService.getAggregator(DataCollection.COUNT) instanceof DataCountAggregator, "count aggregator registered");
            check(dataAggregationService.getAggregator(DataCollection.COUNT_DISTINCT) instanceof DataCountDistinctAggregator, "count distinct aggregator registered");
            check(dataCalcAggregator.isParallelizable() && !dataFirstLastAggregator.isParallelizable() && dataCountAggregator.isParallelizable()
                    && dataCountDistinctAggregator.isParallelizable(), "calc and counts parallelizable, first / last sequential");

            Device utc = device("UTC");
            Device kol = device("Asia/Kolkata");
            Device stj = device("America/St_Johns");

            // ------------------------------------------------------------------
            // Calc values (aggregation time): UTC temperature (one value in the previous hour), Kolkata (+5:30)
            // encrypted people count, St John's (-3:30) integer level
            store(utc, "temp", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, false, false,
                    new long[]{ H0 - 5 * M, H0 + 5 * M, H0 + 25 * M, H0 + 45 * M, H0 + H + 15 * M }, 30.0, 20.5, 22.0, 21.0, 19.0);
            store(kol, "people", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.SUM, true, false,
                    new long[]{ H0 + 10 * M, H0 + 50 * M, H0 + H + 30 * M }, 3, 5, 2);
            store(stj, "level", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.MAX, false, false,
                    new long[]{ H0 + 10 * M, H0 + 40 * M }, 4, 10);
            for ( long h = H0 - H ; h <= H0 + H ; h += H ) aggregate(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, h, false);

            Document t0 = agg(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, utc, H0);
            check(t0 != null && asLong(t0, DataCalcAggregator.F_COUNT) == 3 && Double.valueOf(63.5).equals(t0.get(DataCalcAggregator.F_SUM))
                    && Double.valueOf(20.5).equals(t0.get(DataCalcAggregator.F_MIN)) && Double.valueOf(22.0).equals(t0.get(DataCalcAggregator.F_MAX))
                    && Math.abs(((Number) t0.get(DataCalcAggregator.F_AVG)).doubleValue() - 21.1666666667) < 1e-6, "hourly statistics of a decimal measure, local hour only");
            Document tm1 = agg(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, utc, H0 - H);
            check(tm1 != null && asLong(tm1, DataCalcAggregator.F_COUNT) == 1 && Double.valueOf(30.0).equals(tm1.get(DataCalcAggregator.F_MAX)), "value of the previous local hour in its hour");
            Document k0 = agg(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, kol, H0);
            check(k0 != null && Boolean.TRUE.equals(k0.get(DataAbstractAggregator.F_ENCRYPTED)) && k0.get(DataCalcAggregator.F_SUM) instanceof String
                    && asLong(k0, DataCalcAggregator.F_COUNT) == 2, "statistics of an encrypted field encrypted, count clear");
            check("8".equals(clear(kol, k0, DataCalcAggregator.F_SUM)) && "3".equals(clear(kol, k0, DataCalcAggregator.F_MIN))
                    && "5".equals(clear(kol, k0, DataCalcAggregator.F_MAX)) && "4.0".equals(clear(kol, k0, DataCalcAggregator.F_AVG)), "Kolkata (+5:30) encrypted statistics");
            Document s0 = agg(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, stj, H0);
            check(s0 != null && Long.valueOf(14).equals(s0.get(DataCalcAggregator.F_SUM)) && Long.valueOf(10).equals(s0.get(DataCalcAggregator.F_MAX))
                    && Double.valueOf(7.0).equals(s0.get(DataCalcAggregator.F_AVG)), "St John's (-3:30) integer statistics stay integers");
            commonTestsService.success("[data] Calc hourly statistics verified");

            aggregate(DataCollection.CALCULATION, DataAggregationPeriod.DAY, DAY, false);
            Document td = agg(DataCollection.CALCULATION, DataAggregationPeriod.DAY, utc, DAY);
            check(td != null && asLong(td, DataCalcAggregator.F_COUNT) == 5 && Double.valueOf(112.5).equals(td.get(DataCalcAggregator.F_SUM))
                    && Double.valueOf(19.0).equals(td.get(DataCalcAggregator.F_MIN)) && Double.valueOf(30.0).equals(td.get(DataCalcAggregator.F_MAX))
                    && Double.valueOf(22.5).equals(td.get(DataCalcAggregator.F_AVG)), "daily statistics from the hours");
            Document kd = agg(DataCollection.CALCULATION, DataAggregationPeriod.DAY, kol, DAY);
            check(kd != null && "10".equals(clear(kol, kd, DataCalcAggregator.F_SUM)) && asLong(kd, DataCalcAggregator.F_COUNT) == 3
                    && Boolean.TRUE.equals(kd.get(DataAbstractAggregator.F_ENCRYPTED)), "daily statistics of an encrypted field");
            onTheFly(utc, DataQueryTestTools.field("temp", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, false));
            onTheFly(kol, DataQueryTestTools.field("people", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.SUM, false));
            onTheFly(stj, DataQueryTestTools.field("level", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.MAX, false));
            commonTestsService.success("[data] Calc daily statistics verified, same values computed on the fly");

            // ------------------------------------------------------------------
            // First / last values: UTC index (an hour without value), UTC state stored out of order, UTC array,
            // Kolkata encrypted decimal index
            store(utc, "index", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.INCREASE, false, false,
                    new long[]{ H0 - H + 30 * M, H0 + 10 * M, H0 + 40 * M, H0 + 2 * H + 5 * M }, 1000, 1010, 1025, 1040);
            store(utc, "state", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.LAST, false, false,
                    new long[]{ H0 + 50 * M, H0 + 5 * M }, "closed", "open");
            store(utc, "tags", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.LAST, false, true,
                    new long[]{ H0 + 20 * M }, List.of("a", "b"));
            store(kol, "meter", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.INCREASE, true, false,
                    new long[]{ H0 - 5 * M, H0 + 5 * M, H0 + 55 * M }, 10.5, 11.0, 12.25);
            // Hour after hour: the increase needs the previous hour
            for ( long h = H0 - H ; h <= H0 + 2 * H ; h += H ) aggregate(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, h, false);

            Document im1 = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, utc, "index", H0 - H);
            check(im1 != null && Long.valueOf(0).equals(im1.get(DataFirstLastAggregator.F_INCREASE)), "first data of a field: increase from its first value (0)");
            Document i0 = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, utc, "index", H0);
            check(i0 != null && Long.valueOf(1010).equals(i0.get(DataFirstLastAggregator.F_FIRST)) && Long.valueOf(1025).equals(i0.get(DataFirstLastAggregator.F_LAST))
                    && Long.valueOf(25).equals(i0.get(DataFirstLastAggregator.F_INCREASE)) && asLong(i0, DataFirstLastAggregator.F_COUNT) == 2
                    && i0.getDate(DataFirstLastAggregator.F_FIRST_TIME).getTime() == H0 + 10 * M, "first, last and increase from the previous hour (25)");
            check(agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, utc, "index", H0 + H) == null, "no aggregate for an hour without value");
            Document i2 = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, utc, "index", H0 + 2 * H);
            check(i2 != null && Long.valueOf(15).equals(i2.get(DataFirstLastAggregator.F_INCREASE)), "increase from the last raw value when the previous hour has none (15)");
            Document st0 = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, utc, "state", H0);
            check(st0 != null && "open".equals(st0.get(DataFirstLastAggregator.F_FIRST)) && "closed".equals(st0.get(DataFirstLastAggregator.F_LAST))
                    && !st0.containsKey(DataFirstLastAggregator.F_INCREASE), "text first / last by time whatever the storage order, no increase");
            Document tg0 = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, utc, "tags", H0);
            check(tg0 != null && List.of("a", "b").equals(tg0.get(DataFirstLastAggregator.F_LAST)), "array kept as is");
            Document m0 = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, kol, "meter", H0);
            check(m0 != null && Boolean.TRUE.equals(m0.get(DataAbstractAggregator.F_ENCRYPTED)) && m0.get(DataFirstLastAggregator.F_LAST) instanceof String
                    && "12.25".equals(clear(kol, m0, DataFirstLastAggregator.F_LAST)) && "1.75".equals(clear(kol, m0, DataFirstLastAggregator.F_INCREASE)),
                    "Kolkata (+5:30) encrypted values kept encrypted, encrypted increase (1.75)");
            commonTestsService.success("[data] First / last hourly values and increase verified");

            aggregate(DataCollection.FIRST_LAST, DataAggregationPeriod.DAY, DAY, false);
            Document id = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.DAY, utc, "index", DAY);
            check(id != null && Long.valueOf(1000).equals(id.get(DataFirstLastAggregator.F_FIRST)) && Long.valueOf(1040).equals(id.get(DataFirstLastAggregator.F_LAST))
                    && Long.valueOf(40).equals(id.get(DataFirstLastAggregator.F_INCREASE)) && asLong(id, DataFirstLastAggregator.F_COUNT) == 4, "daily first, last and increase (40)");
            Document md = agg(DataCollection.FIRST_LAST, DataAggregationPeriod.DAY, kol, "meter", DAY);
            check(md != null && "10.5".equals(clear(kol, md, DataFirstLastAggregator.F_FIRST)) && "1.75".equals(clear(kol, md, DataFirstLastAggregator.F_INCREASE)),
                    "daily encrypted first value and increase");
            onTheFly(utc, DataQueryTestTools.field("index", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.INCREASE, false),
                    DataQueryTestTools.field("state", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.LAST, false),
                    DataQueryTestTools.field("tags", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.LAST, true));
            onTheFly(kol, DataQueryTestTools.field("meter", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.INCREASE, false));
            commonTestsService.success("[data] First / last daily values and increase verified, same values computed on the fly");

            // ------------------------------------------------------------------
            // Counts: UTC presses (one in the previous local hour), Kolkata encrypted events (counted, never decrypted)
            store(utc, "press", DeviceFamilyFieldType.BOOLEAN, DeviceFamilyAggregation.COUNT, false, false,
                    new long[]{ H0 - 5 * M, H0 + 50 * M, H0 + 5 * M, H0 + 10 * M, H0 + H + 5 * M }, true, true, false, true, true);
            store(kol, "event", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COUNT, true, false,
                    new long[]{ H0 + M, H0 + 2 * M }, "door", "door");
            for ( long h = H0 - H ; h <= H0 + H ; h += H ) aggregate(DataCollection.COUNT, DataAggregationPeriod.HOUR, h, false);
            Document p0 = agg(DataCollection.COUNT, DataAggregationPeriod.HOUR, utc, H0);
            check(p0 != null && Long.valueOf(3).equals(p0.get(DataCountAggregator.F_COUNT)) && p0.getDate(DataCountAggregator.F_FIRST_TIME).getTime() == H0 + 5 * M
                    && p0.getDate(DataCountAggregator.F_LAST_TIME).getTime() == H0 + 50 * M, "hourly count with first and last times");
            Document e0 = agg(DataCollection.COUNT, DataAggregationPeriod.HOUR, kol, H0);
            check(e0 != null && Long.valueOf(2).equals(e0.get(DataCountAggregator.F_COUNT)) && !e0.containsKey(DataAbstractAggregator.F_ENCRYPTED), "Kolkata (+5:30) encrypted values counted");
            aggregate(DataCollection.COUNT, DataAggregationPeriod.DAY, DAY, false);
            Document pd = agg(DataCollection.COUNT, DataAggregationPeriod.DAY, utc, DAY);
            check(pd != null && Long.valueOf(5).equals(pd.get(DataCountAggregator.F_COUNT)) && pd.getDate(DataCountAggregator.F_FIRST_TIME).getTime() == H0 - 5 * M,
                    "daily sum of the hourly counts (5)");
            onTheFly(utc, DataQueryTestTools.field("press", DeviceFamilyFieldType.BOOLEAN, DeviceFamilyAggregation.COUNT, false));
            onTheFly(kol, DataQueryTestTools.field("event", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COUNT, false));
            commonTestsService.success("[data] Count hourly and daily aggregation verified, same values computed on the fly");

            // ------------------------------------------------------------------
            // Distinct counts: UTC badges over two hours (A, B, A then A, C), Kolkata encrypted badges (X, X, Y)
            store(utc, "badge", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COUNT_DISTINCT, false, false,
                    new long[]{ H0 + 5 * M, H0 + 15 * M, H0 + 25 * M, H0 + H + 5 * M, H0 + H + 15 * M }, "A", "B", "A", "A", "C");
            store(kol, "badge", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COUNT_DISTINCT, true, false,
                    new long[]{ H0 + 5 * M, H0 + 15 * M, H0 + 25 * M }, "X", "X", "Y");
            for ( long h = H0 ; h <= H0 + H ; h += H ) aggregate(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.HOUR, h, false);
            Document b0 = agg(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.HOUR, utc, H0);
            check(b0 != null && Long.valueOf(2).equals(b0.get(DataCountDistinctAggregator.F_DISTINCT)) && Long.valueOf(3).equals(b0.get(DataCountDistinctAggregator.F_COUNT))
                    && !b0.containsKey(DataCountDistinctAggregator.F_CAPPED), "hourly distinct count (2 of 3 values)");
            Document x0 = agg(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.HOUR, kol, H0);
            check(x0 != null && Long.valueOf(2).equals(x0.get(DataCountDistinctAggregator.F_DISTINCT)), "Kolkata (+5:30) encrypted values compared decrypted (2)");
            aggregate(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.DAY, DAY, false);
            Document bd = agg(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.DAY, utc, DAY);
            check(bd != null && Long.valueOf(3).equals(bd.get(DataCountDistinctAggregator.F_DISTINCT)) && Long.valueOf(5).equals(bd.get(DataCountDistinctAggregator.F_COUNT))
                    && !bd.containsKey(DataCountDistinctAggregator.F_PARTIAL), "daily distinct count from the raw values (3, not 2 + 2)");
            onTheFly(utc, DataQueryTestTools.field("badge", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COUNT_DISTINCT, false));
            onTheFly(kol, DataQueryTestTools.field("badge", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COUNT_DISTINCT, false));
            // Raw values of the second hour removed (retention): the day keeps a lower bound, flagged partial
            mongoTemplate.getCollection(DataCollection.COUNT_DISTINCT.getCollectionName()).deleteMany(new Document(DataRawValue.F_META_DEVICE_ID, utc.getId())
                    .append(DataRawValue.F_AGGREGATION_TIME, new Document("$gte", new Date(H0 + H))));
            aggregate(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.DAY, DAY, false);
            Document bp = agg(DataCollection.COUNT_DISTINCT, DataAggregationPeriod.DAY, utc, DAY);
            check(bp != null && Boolean.TRUE.equals(bp.get(DataCountDistinctAggregator.F_PARTIAL)) && Long.valueOf(2).equals(bp.get(DataCountDistinctAggregator.F_DISTINCT))
                    && Long.valueOf(5).equals(bp.get(DataCountDistinctAggregator.F_COUNT)), "day with removed raw values: lower bound flagged partial");
            commonTestsService.success("[data] Count distinct hourly and daily aggregation verified");

            // ------------------------------------------------------------------
            // Replay: same result, no duplicate; stop requested
            aggregate(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, H0, false);
            aggregate(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, H0, false);
            check(countAt(DataCollection.CALCULATION, utc, H0) == 1 && Double.valueOf(63.5).equals(agg(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, utc, H0).get(DataCalcAggregator.F_SUM))
                    && countAt(DataCollection.FIRST_LAST, utc, H0) == 3
                    && Long.valueOf(25).equals(agg(DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, utc, "index", H0).get(DataFirstLastAggregator.F_INCREASE)),
                    "replayed hours identical, no duplicate");
            for ( DataCollection c : TESTED ) {
                try {
                    aggregate(c, DataAggregationPeriod.HOUR, H0, true);
                    check(false, "stop request ignored by " + c.getCollectionName());
                } catch (ITParseException x) {
                    check("data-aggr-job-interrupted".equals(x.getMessage()), "aggregation of " + c.getCollectionName() + " stopped on request");
                }
            }
            commonTestsService.success("[data] Value aggregations replay and stop verified");
        } finally {
            cleanTests();
        }
    }

    // ==========================
    // Helpers

    protected void check(boolean ok, String label) throws ITParseException {
        if ( ok ) return;
        commonTestsService.error("[data] Value aggregation test failed: {}", label);
        throw new ITParseException("[data] value aggregation test failed: " + label);
    }

    /**
     * The query reads the stored aggregates (2001: aggregated, before the live window) and computes the same values on
     * the fly from the non aggregated values: both must be identical, hours and days
     */
    protected void onTheFly(Device dev, DevFamilyField... fields) throws ITParseException {
        Device d = devicesRepository.findOneDeviceById(dev.getId());
        List<DevFamilyField> fl = List.of(fields);
        List<String> names = fl.stream().map(DevFamilyField::getName).toList();
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            long from = DAY - DataAggregationClock.DAY_MS, to = DAY + 2 * DataAggregationClock.DAY_MS;
            DataAggregatedQueryService.Result stored = dataAggregatedQueryService.read(d, null, fl, p, from, to, Now.NowUtcMs());
            DataAggregatedQueryService.Result live = dataAggregatedQueryService.readLive(d, null, fl, p, from, to);
            String diff = DataQueryTestTools.diff(stored, live, names);
            if ( diff != null ) commonTestsService.error("[data] {} {} stored vs on the fly: {}", names, p.getValue(), diff);
            check(DataQueryTestTools.count(stored, names) > 0 && diff == null && stored.provisionalFromMs() == null && live.provisionalFromMs() != null,
                    names + " " + p.getValue() + ": query of the stored aggregates identical to the on the fly computation");
        }
    }

    protected Device device(String timezone) {
        Device d = Device.newDevice("test-data-value");
        d.setName(TEST_DEVICE_NAME);
        d.setDevState(DeviceState.OPEN);
        d.setTimezone(timezone);
        return devicesRepository.save(d);
    }

    /**
     * Store values given by their aggregation time (local time of the device)
     */
    protected void store(Device d, String name, DeviceFamilyFieldType type, DeviceFamilyAggregation aggregation, boolean encrypted,
                         boolean array, long[] aggrTimes, Object... values) throws ITParseException {
        ArrayList<DataStorePoint> pts = new ArrayList<>();
        for ( int i = 0 ; i < aggrTimes.length ; i++ ) {
            // Real time of the local time: the offset of these dates is constant (no daylight saving time change)
            long offset = Device.toAggregationTimeMs(aggrTimes[i], d.getTimezone()) - aggrTimes[i];
            DataStorePoint p = DataStorePoint.of(name, type, aggregation, values[i]).at(aggrTimes[i] - offset);
            if ( encrypted ) p.encrypted();
            if ( array ) p.asArray();
            pts.add(p);
        }
        dataStoreService.store(d, pts);
    }

    /**
     * Aggregate a period as the framework does: previous results removed, then aggregated
     */
    protected void aggregate(DataCollection c, DataAggregationPeriod p, long from, boolean stop) throws ITParseException {
        dataAggregationMongoTarget.deletePeriod(c, p, from, from + p.getDurationMs());
        DataAggregator a = switch (c) {
            case CALCULATION -> dataCalcAggregator;
            case FIRST_LAST -> dataFirstLastAggregator;
            case COUNT -> dataCountAggregator;
            default -> dataCountDistinctAggregator;
        };
        a.aggregate(new DataAggregationContext("test", p, c, from, from + p.getDurationMs(), false, dataAggregationMongoTarget, () -> stop));
    }

    protected Document agg(DataCollection c, DataAggregationPeriod p, Device d, long start) {
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p))
                .find(new Document(DataRawValue.F_META_DEVICE_ID, d.getId()).append(DataRawValue.F_TIME, new Date(start))).first();
    }

    protected Document agg(DataCollection c, DataAggregationPeriod p, Device d, String name, long start) {
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p))
                .find(new Document(DataRawValue.F_META_DEVICE_ID, d.getId()).append(DataRawValue.F_META_NAME, name)
                        .append(DataRawValue.F_TIME, new Date(start))).first();
    }

    protected long countAt(DataCollection c, Device d, long start) {
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, DataAggregationPeriod.HOUR))
                .countDocuments(new Document(DataRawValue.F_META_DEVICE_ID, d.getId()).append(DataRawValue.F_TIME, new Date(start)));
    }

    protected String clear(Device d, Document agg, String field) {
        if ( agg == null ) return null;
        return dataStoreService.decryptToString(dataStoreService.getKeyedDevice(d.getId()), agg.get(field));
    }

    protected static long asLong(Document d, String f) {
        return ( d.get(f) instanceof Number n ) ? n.longValue() : -1;
    }
}
