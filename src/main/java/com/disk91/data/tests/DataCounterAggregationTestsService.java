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

import java.util.List;
import com.disk91.data.interfaces.DataAggregationClock;
import com.disk91.common.tools.Now;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.data.services.DataAggregatedQueryService;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.aggregators.DataCounterAggregator;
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
 * Functional tests of the counter aggregation on stored values: increase with resets, start from the previous hour
 * or from the last raw value, devices in shifted timezones (+5:30, -3:30), encrypted counter, decimal counter, daily
 * sum, replay, stop. The values are stored in 2001 to never mix with real data.
 */
@Service
public class DataCounterAggregationTestsService {

    protected static final String TEST_DEVICE_NAME = "Test Device for Counter Aggregation";
    protected static final long H = DataAggregationClock.HOUR_MS;
    protected static final long M = 60_000L;
    // Local hour 10:00 of 2001-03-10 (aggregation time)
    protected static final long H0 = Instant.parse("2001-03-10T10:00:00Z").toEpochMilli();
    protected static final long DAY = Instant.parse("2001-03-10T00:00:00Z").toEpochMilli();

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected DataCounterAggregator dataCounterAggregator;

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
            mongoTemplate.getCollection(DataCollection.COUNTER.getCollectionName()).deleteMany(f);
            for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
                mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COUNTER, p)).deleteMany(f);
            }
            deviceCache.deleteDevice(d, DeviceHistoryReason.NO_REASON);
        }
    }

    /**
     * Run the counter aggregation tests
     * @throws ITParseException - on the first failure
     */
    public void runTests() throws ITParseException {
        commonTestsService.info("[data] Counter aggregation");
        cleanTests();
        try {
            check(dataAggregationService.getAggregator(DataCollection.COUNTER) instanceof DataCounterAggregator, "counter aggregator registered");

            // ------------------------------------------------------------------
            // Values (aggregation time): UTC integer counter with a reset and an hour without value, Kolkata (+5:30)
            // encrypted counter, St John's (-3:30) decimal counter
            Device utc = device("UTC");
            Device kol = device("Asia/Kolkata");
            Device stj = device("America/St_Johns");
            store(utc, "pulses", DeviceFamilyFieldType.INTEGER, false, new long[]{ H0 - H + 10 * M, H0 - H + 40 * M, H0 + 5 * M, H0 + 20 * M, H0 + 35 * M, H0 + 50 * M, H0 + 2 * H + 10 * M },
                    100, 105, 110, 120, 3, 10, 15);
            store(kol, "pulses", DeviceFamilyFieldType.INTEGER, true, new long[]{ H0 - 5 * M, H0 + 5 * M, H0 + 30 * M, H0 + 55 * M, H0 + H + 5 * M },
                    45, 50, 60, 62, 70);
            store(stj, "level", DeviceFamilyFieldType.DOUBLE, false, new long[]{ H0 + 10 * M, H0 + 40 * M, H0 + H + 10 * M },
                    1.5, 2.25, 3.0);
            Document raw = mongoTemplate.getCollection(DataCollection.COUNTER.getCollectionName())
                    .find(new Document(DataRawValue.F_META_DEVICE_ID, kol.getId())).first();
            check(raw != null && raw.containsKey(DataRawValue.F_ENCRYPTED_VALUE) && !raw.containsKey(DataRawValue.F_VALUE), "encrypted raw values");

            // ------------------------------------------------------------------
            // Hourly aggregation, hour after hour (a counter needs the previous hour)
            for ( long h = H0 - H ; h <= H0 + 2 * H ; h += H ) aggregate(DataAggregationPeriod.HOUR, h, false);

            Document u0 = hour(utc, H0);
            check(u0 != null && Long.valueOf(25).equals(u0.get(DataCounterAggregator.F_INCREASE)) && Long.valueOf(10).equals(u0.get(DataCounterAggregator.F_LAST))
                    && asLong(u0, DataCounterAggregator.F_COUNT) == 4 && asLong(u0, DataCounterAggregator.F_RESETS) == 1, "increase with reset from the previous hour (25)");
            check(u0.getDate(DataCounterAggregator.F_LAST_TIME).getTime() == H0 + 50 * M, "real time of the last value");
            Document um1 = hour(utc, H0 - H);
            check(um1 != null && Long.valueOf(5).equals(um1.get(DataCounterAggregator.F_INCREASE)), "first data of a counter: start at its first value (5)");
            check(hour(utc, H0 + H) == null, "no aggregate for an hour without value");
            Document u2 = hour(utc, H0 + 2 * H);
            check(u2 != null && Long.valueOf(5).equals(u2.get(DataCounterAggregator.F_INCREASE)), "start from the last raw value when the previous hour has none (5)");
            commonTestsService.success("[data] Counter hourly increase, resets and start values verified");

            Document k0 = hour(kol, H0);
            check(k0 != null && Boolean.TRUE.equals(k0.get(DataCounterAggregator.F_ENCRYPTED)) && k0.get(DataCounterAggregator.F_INCREASE) instanceof String
                    && !"17".equals(k0.get(DataCounterAggregator.F_INCREASE)), "aggregate of an encrypted counter encrypted");
            check("17".equals(clear(kol, k0, DataCounterAggregator.F_INCREASE)) && "62".equals(clear(kol, k0, DataCounterAggregator.F_LAST))
                    && asLong(k0, DataCounterAggregator.F_COUNT) == 3, "Kolkata (+5:30) local hour only, start from the previous hour (17)");
            check("8".equals(clear(kol, hour(kol, H0 + H), DataCounterAggregator.F_INCREASE)), "Kolkata next local hour (8)");
            Document s0 = hour(stj, H0);
            check(s0 != null && Double.valueOf(0.75).equals(s0.get(DataCounterAggregator.F_INCREASE)) && Double.valueOf(2.25).equals(s0.get(DataCounterAggregator.F_LAST)),
                    "St John's (-3:30) decimal counter, first value as start (0.75)");
            commonTestsService.success("[data] Counter aggregation of shifted timezones, encrypted and decimal counters verified");

            // ------------------------------------------------------------------
            // Daily aggregation: sum of the hourly aggregates of the local day
            aggregate(DataAggregationPeriod.DAY, DAY, false);
            Document ud = day(utc);
            check(ud != null && Long.valueOf(35).equals(ud.get(DataCounterAggregator.F_INCREASE)) && Long.valueOf(15).equals(ud.get(DataCounterAggregator.F_LAST))
                    && asLong(ud, DataCounterAggregator.F_COUNT) == 7 && asLong(ud, DataCounterAggregator.F_RESETS) == 1, "daily sum of the hours (35)");
            Document kd = day(kol);
            check(kd != null && Boolean.TRUE.equals(kd.get(DataCounterAggregator.F_ENCRYPTED)) && "25".equals(clear(kol, kd, DataCounterAggregator.F_INCREASE))
                    && "70".equals(clear(kol, kd, DataCounterAggregator.F_LAST)), "daily sum of an encrypted counter (25), encrypted");
            Document sd = day(stj);
            check(sd != null && Double.valueOf(1.5).equals(sd.get(DataCounterAggregator.F_INCREASE)) && asLong(sd, DataCounterAggregator.F_COUNT) == 3, "daily sum of a decimal counter (1.5)");
            for ( Device dv : List.of(utc, kol) ) onTheFly(dv, DataQueryTestTools.field("pulses", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.COUNTER, false));
            onTheFly(stj, DataQueryTestTools.field("level", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.COUNTER, false));
            commonTestsService.success("[data] Counter daily aggregation verified, same values computed on the fly");

            // ------------------------------------------------------------------
            // Replay of an hour: same result, no duplicate; stop requested
            aggregate(DataAggregationPeriod.HOUR, H0, false);
            long n = mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COUNTER, DataAggregationPeriod.HOUR))
                    .countDocuments(new Document(DataRawValue.F_META_DEVICE_ID, utc.getId()).append(DataRawValue.F_TIME, new Date(H0)));
            check(n == 1 && Long.valueOf(25).equals(hour(utc, H0).get(DataCounterAggregator.F_INCREASE)), "replayed hour identical, no duplicate");
            try {
                aggregate(DataAggregationPeriod.HOUR, H0, true);
                check(false, "stop request ignored");
            } catch (ITParseException x) {
                check("data-aggr-job-interrupted".equals(x.getMessage()), "aggregation stopped on request");
            }
            commonTestsService.success("[data] Counter aggregation replay and stop verified");
        } finally {
            cleanTests();
        }
    }

    // ==========================
    // Helpers

    protected void check(boolean ok, String label) throws ITParseException {
        if ( ok ) return;
        commonTestsService.error("[data] Counter aggregation test failed: {}", label);
        throw new ITParseException("[data] counter aggregation test failed: " + label);
    }

    protected Device device(String timezone) {
        Device d = Device.newDevice("test-data-counter");
        d.setName(TEST_DEVICE_NAME);
        d.setDevState(DeviceState.OPEN);
        d.setTimezone(timezone);
        return devicesRepository.save(d);
    }

    /**
     * Store counter values given by their aggregation time (local time of the device)
     */
    protected void store(Device d, String name, DeviceFamilyFieldType type, boolean encrypted, long[] aggrTimes, Object... values) throws ITParseException {
        ArrayList<DataStorePoint> pts = new ArrayList<>();
        for ( int i = 0 ; i < aggrTimes.length ; i++ ) {
            // Real time of the local time: the offset of these dates is constant (no daylight saving time change)
            long offset = Device.toAggregationTimeMs(aggrTimes[i], d.getTimezone()) - aggrTimes[i];
            DataStorePoint p = DataStorePoint.of(name, type, DeviceFamilyAggregation.COUNTER, values[i]).at(aggrTimes[i] - offset);
            pts.add(encrypted ? p.encrypted() : p);
        }
        dataStoreService.store(d, pts);
    }

    /**
     * Aggregate a period as the framework does: previous results removed, then aggregated
     */
    /**
     * The query reads the stored aggregates and computes the same values on the fly from the raw values: both must be
     * identical, hours and days
     */
    protected void onTheFly(Device dev, DevFamilyField field) throws ITParseException {
        Device d = devicesRepository.findOneDeviceById(dev.getId());
        List<String> names = List.of(field.getName());
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            long from = DAY - DataAggregationClock.DAY_MS, to = DAY + 2 * DataAggregationClock.DAY_MS;
            DataAggregatedQueryService.Result stored = dataAggregatedQueryService.read(d, null, List.of(field), p, from, to, Now.NowUtcMs());
            DataAggregatedQueryService.Result live = dataAggregatedQueryService.readLive(d, null, List.of(field), p, from, to);
            String diff = DataQueryTestTools.diff(stored, live, names);
            if ( diff != null ) commonTestsService.error("[data] counter {} {} stored vs on the fly: {}", d.getTimezone(), p.getValue(), diff);
            check(DataQueryTestTools.count(stored, names) > 0 && diff == null, "counter " + d.getTimezone() + " " + p.getValue() + ": stored identical to the on the fly computation");
        }
    }

    protected void aggregate(DataAggregationPeriod p, long from, boolean stop) throws ITParseException {
        dataAggregationMongoTarget.deletePeriod(DataCollection.COUNTER, p, from, from + p.getDurationMs());
        dataCounterAggregator.aggregate(new DataAggregationContext("test", p, DataCollection.COUNTER, from, from + p.getDurationMs(),
                false, dataAggregationMongoTarget, () -> stop));
    }

    protected Document hour(Device d, long hourStart) {
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COUNTER, DataAggregationPeriod.HOUR))
                .find(new Document(DataRawValue.F_META_DEVICE_ID, d.getId()).append(DataRawValue.F_TIME, new Date(hourStart))).first();
    }

    protected Document day(Device d) {
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COUNTER, DataAggregationPeriod.DAY))
                .find(new Document(DataRawValue.F_META_DEVICE_ID, d.getId()).append(DataRawValue.F_TIME, new Date(DAY))).first();
    }

    protected String clear(Device d, Document agg, String field) {
        if ( agg == null ) return null;
        return dataStoreService.decryptToString(dataStoreService.getKeyedDevice(d.getId()), agg.get(field));
    }

    protected static long asLong(Document d, String f) {
        return ( d.get(f) instanceof Number n ) ? n.longValue() : -1;
    }
}
