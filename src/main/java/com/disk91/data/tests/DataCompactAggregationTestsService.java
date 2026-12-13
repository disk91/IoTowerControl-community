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
import com.disk91.data.api.interfaces.DataPointResponseItf;
import com.disk91.data.services.DataAggregatedQueryService;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.aggregators.DataAbstractAggregator;
import com.disk91.data.aggregators.DataCompactAggregator;
import com.disk91.data.aggregators.DataCompactPosition;
import com.disk91.data.aggregators.DataCompactValues;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataAggregationMongoTarget;
import com.disk91.data.services.DataAggregationService;
import com.disk91.data.services.DataStoreService;
import com.disk91.devices.interfaces.*;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.repositories.DeviceFamilyRepository;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.devices.services.DeviceCache;
import com.disk91.devices.services.DeviceFamilyCache;
import com.disk91.users.tests.UsersTestsService;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * Functional tests of the compaction (collection data_raw_compact) on stored values: changes of a text, of an
 * encrypted integer, of an array, slots of a value changing too often, position with accuracy (still hour, moving
 * hour), encrypted position, local hour of a shifted timezone, daily compaction from the raw values, replay and stop.
 * The values are stored in 2001 to never mix with real data.
 */
@Service
public class DataCompactAggregationTestsService {

    protected static final String TEST_DEVICE_NAME = "Test Device for Compact Aggregation";
    protected static final String TEST_FAMILY_NAME = "ITC Test Compact Family";
    protected static final long H = DataAggregationClock.HOUR_MS;
    protected static final long M = 60_000L;
    // Local hour 10:00 of 2001-03-10 (aggregation time)
    protected static final long H0 = Instant.parse("2001-03-10T10:00:00Z").toEpochMilli();
    protected static final long DAY = Instant.parse("2001-03-10T00:00:00Z").toEpochMilli();
    protected static final double LAT = 48.8566, LON = 2.3522;

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected DataCompactAggregator dataCompactAggregator;

    @Autowired
    protected DataAggregationService dataAggregationService;

    @Autowired
    protected DataAggregationMongoTarget dataAggregationMongoTarget;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected DeviceFamilyRepository deviceFamilyRepository;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataAggregatedQueryService dataAggregatedQueryService;

    /**
     * Remove the test devices, their raw values and aggregates, and the test family
     */
    public void cleanTests() {
        for ( Device d : devicesRepository.findAll() ) {
            if ( !TEST_DEVICE_NAME.equals(d.getName()) ) continue;
            Document f = new Document(DataRawValue.F_META_DEVICE_ID, d.getId());
            mongoTemplate.getCollection(DataCollection.COMPACT.getCollectionName()).deleteMany(f);
            for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
                mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COMPACT, p)).deleteMany(f);
            }
            deviceCache.deleteDevice(d, DeviceHistoryReason.NO_REASON);
        }
        for ( DeviceFamily f : deviceFamilyRepository.findAll() ) {
            if ( TEST_FAMILY_NAME.equals(f.getName()) ) deviceFamilyCache.deleteFamily(f);
        }
    }

    /**
     * Run the compaction tests
     * @throws ITParseException - on the first failure
     */
    public void runTests() throws ITParseException {
        commonTestsService.info("[data] Compact aggregation (value changes, positions)");
        cleanTests();
        try {
            check(dataAggregationService.getAggregator(DataCollection.COMPACT) instanceof DataCompactAggregator && dataCompactAggregator.isParallelizable(),
                    "compact aggregator registered, parallelizable");

            // Family: a position with accuracy, an encrypted position, values
            DeviceFamily fam = DeviceFamily.newDeviceFamily(UsersTestsService.testNormalUserLogin, DeviceFamilyScope.PERSONAL, Now.NowUtcMs());
            fam.setName(TEST_FAMILY_NAME);
            fam.setDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.OBJECT));
            fam.getDataStruct().add(field("latitude", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE, false, false));
            fam.getDataStruct().add(field("longitude", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LONGITUDE, false, false));
            fam.getDataStruct().add(field("accuracy", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.ACCURACY_METER, false, false));
            fam.getDataStruct().add(field("home_lat", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE, false, true));
            fam.getDataStruct().add(field("home_lon", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LONGITUDE, false, true));
            fam.getDataStruct().add(field("state", DeviceFamilyFieldType.STRING, DeviceFamilyFieldUnit.NONE, false, false));
            fam.getDataStruct().add(field("mode", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.NONE, false, true));
            fam.getDataStruct().add(field("tags", DeviceFamilyFieldType.STRING, DeviceFamilyFieldUnit.NONE, true, false));
            fam.getDataStruct().add(field("flag", DeviceFamilyFieldType.BOOLEAN, DeviceFamilyFieldUnit.NONE, false, false));
            fam = deviceFamilyCache.saveFamily(fam);
            Device utc = device("UTC", fam.getId());
            Device kol = device("Asia/Kolkata", fam.getId());

            // Position: still in H0 (GPS noise of ~5 m, accuracy 5 m), 1 km north in H0+1h (accuracy 3 m)
            for ( int i = 0 ; i < 6 ; i++ ) {
                double noise = ( i % 2 ) * 0.00005;
                store(utc, H0 + i * 10 * M, false, false, DeviceFamilyFieldType.DOUBLE, "latitude", LAT + noise, "longitude", LON, "accuracy", 5.0);
            }
            for ( int i = 1 ; i <= 10 ; i++ ) {
                store(utc, H0 + H + i * 5 * M, false, false, DeviceFamilyFieldType.DOUBLE, "latitude", LAT + i * 0.000899322, "longitude", LON, "accuracy", 3.0);
            }
            store(utc, H0 + 10 * M, true, false, DeviceFamilyFieldType.DOUBLE, "home_lat", 45.0, "home_lon", 5.0);
            // Values: text changes, encrypted integer, array, a flag changing every 30 s in H0+1h
            store(utc, H0 + 5 * M, false, false, DeviceFamilyFieldType.STRING, "state", "open");
            store(utc, H0 + 15 * M, false, false, DeviceFamilyFieldType.STRING, "state", "open");
            store(utc, H0 + 30 * M, false, false, DeviceFamilyFieldType.STRING, "state", "closed");
            store(utc, H0 + 45 * M, false, false, DeviceFamilyFieldType.STRING, "state", "open");
            store(utc, H0 + 5 * M, true, false, DeviceFamilyFieldType.INTEGER, "mode", 1);
            store(utc, H0 + 20 * M, true, false, DeviceFamilyFieldType.INTEGER, "mode", 1);
            store(utc, H0 + 40 * M, true, false, DeviceFamilyFieldType.INTEGER, "mode", 2);
            store(utc, H0 + 5 * M, false, true, DeviceFamilyFieldType.STRING, "tags", List.of("a", "b"));
            store(utc, H0 + 25 * M, false, true, DeviceFamilyFieldType.STRING, "tags", List.of("a", "b"));
            store(utc, H0 + 35 * M, false, true, DeviceFamilyFieldType.STRING, "tags", List.of("c"));
            for ( int i = 0 ; i < 120 ; i++ ) store(utc, H0 + H + i * 30_000L, false, false, DeviceFamilyFieldType.BOOLEAN, "flag", i % 2 == 0);
            // Kolkata (+5:30): one value in the previous local hour, two in the local hour
            store(kol, H0 - 5 * M, false, false, DeviceFamilyFieldType.STRING, "state", "idle");
            store(kol, H0 + 5 * M, false, false, DeviceFamilyFieldType.STRING, "state", "on");
            store(kol, H0 + 50 * M, false, false, DeviceFamilyFieldType.STRING, "state", "on");

            for ( long h = H0 ; h <= H0 + H ; h += H ) aggregate(DataAggregationPeriod.HOUR, h, false);

            // ------------------------------------------------------------------
            // Hourly values
            Document st = agg(DataAggregationPeriod.HOUR, utc, "state", H0);
            check(st != null && DataCompactAggregator.KIND_VALUES.equals(st.get(DataCompactAggregator.F_KIND))
                    && DataCompactValues.MODE_CHANGES.equals(st.get(DataCompactValues.F_MODE)) && Long.valueOf(4).equals(st.get(DataCompactValues.F_COUNT)), "text compacted as changes");
            List<Document> seg = st.getList(DataCompactValues.F_SEGMENTS, Document.class);
            check(seg.size() == 3 && "open".equals(seg.get(0).get(DataCompactValues.S_VALUE)) && Long.valueOf(2).equals(seg.get(0).get(DataCompactValues.S_COUNT))
                    && seg.get(0).getDate(DataCompactValues.S_TO).getTime() == H0 + 15 * M && "closed".equals(seg.get(1).get(DataCompactValues.S_VALUE))
                    && "open".equals(st.get(DataCompactValues.F_LAST)), "segments open (2), closed, open with their times");
            Document md = agg(DataAggregationPeriod.HOUR, utc, "mode", H0);
            List<Document> ms = ( md != null ) ? md.getList(DataCompactValues.F_SEGMENTS, Document.class) : List.of();
            check(md != null && Boolean.TRUE.equals(md.get(DataAbstractAggregator.F_ENCRYPTED)) && ms.size() == 2 && ms.get(0).get(DataCompactValues.S_VALUE) instanceof String
                    && !"1".equals(ms.get(0).get(DataCompactValues.S_VALUE)) && "1".equals(clear(utc, ms.get(0).get(DataCompactValues.S_VALUE)))
                    && "2".equals(clear(utc, ms.get(1).get(DataCompactValues.S_VALUE))), "encrypted values compared decrypted, kept encrypted (1, 2)");
            Document tg = agg(DataAggregationPeriod.HOUR, utc, "tags", H0);
            List<Document> ts = ( tg != null ) ? tg.getList(DataCompactValues.F_SEGMENTS, Document.class) : List.of();
            check(ts.size() == 2 && List.of("a", "b").equals(ts.get(0).get(DataCompactValues.S_VALUE)) && List.of("c").equals(ts.get(1).get(DataCompactValues.S_VALUE)), "arrays compacted");
            Document fl = agg(DataAggregationPeriod.HOUR, utc, "flag", H0 + H);
            check(fl != null && DataCompactValues.MODE_SLOTS.equals(fl.get(DataCompactValues.F_MODE)) && Long.valueOf(M).equals(fl.get(DataCompactValues.F_SLOT_MS))
                    && fl.getList(DataCompactValues.F_SLOTS, Document.class).size() == 60 && Long.valueOf(120).equals(fl.get(DataCompactValues.F_COUNT)),
                    "value changing too often: 60 slots of 1 minute");
            Document k = agg(DataAggregationPeriod.HOUR, kol, "state", H0);
            check(k != null && k.getList(DataCompactValues.F_SEGMENTS, Document.class).size() == 1 && Long.valueOf(2).equals(k.get(DataCompactValues.F_COUNT)),
                    "Kolkata (+5:30) local hour only");
            commonTestsService.success("[data] Compact hourly value changes, encrypted values, arrays and slots verified");

            // ------------------------------------------------------------------
            // Hourly positions
            Document p0 = agg(DataAggregationPeriod.HOUR, utc, "latitude", H0);
            Document pos0 = ( p0 != null ) ? p0.get(DataCompactAggregator.F_POSITION, Document.class) : null;
            check(p0 != null && DataCompactAggregator.KIND_POSITION.equals(p0.get(DataCompactAggregator.F_KIND)) && "longitude".equals(p0.get(DataCompactAggregator.F_LON_NAME))
                    && "accuracy".equals(p0.get(DataCompactAggregator.F_ACC_NAME)) && Long.valueOf(6).equals(p0.get(DataCompactAggregator.F_COUNT)) && pos0 != null,
                    "position compacted under the latitude field");
            check(agg(DataAggregationPeriod.HOUR, utc, "longitude", H0) == null && agg(DataAggregationPeriod.HOUR, utc, "accuracy", H0) == null,
                    "longitude and accuracy consumed by the position");
            check(Boolean.TRUE.equals(pos0.get(DataCompactPosition.F_STILL)) && Double.valueOf(0.0).equals(pos0.get(DataCompactPosition.F_DISTANCE)),
                    "GPS noise: still, no distance");
            Document p1 = agg(DataAggregationPeriod.HOUR, utc, "latitude", H0 + H);
            Document pos1 = ( p1 != null ) ? p1.get(DataCompactAggregator.F_POSITION, Document.class) : null;
            check(pos1 != null && Boolean.FALSE.equals(pos1.get(DataCompactPosition.F_STILL)) && Math.abs(pos1.getDouble(DataCompactPosition.F_DISTANCE) - 900) < 10
                    && pos1.getList(DataCompactPosition.F_TRACK, Object.class).size() == 2, "moving: 900 m in the hour, straight track of 2 points");
            Document hp = agg(DataAggregationPeriod.HOUR, utc, "home_lat", H0);
            check(hp != null && Boolean.TRUE.equals(hp.get(DataAbstractAggregator.F_ENCRYPTED)) && hp.get(DataCompactAggregator.F_POSITION) instanceof String
                    && Document.parse(clear(utc, hp.get(DataCompactAggregator.F_POSITION))).get(DataCompactPosition.F_COUNT, Number.class).longValue() == 1,
                    "encrypted position stored as one encrypted summary");
            commonTestsService.success("[data] Compact hourly positions (still, moving, encrypted) verified");

            // ------------------------------------------------------------------
            // Daily, from the raw values
            aggregate(DataAggregationPeriod.DAY, DAY, false);
            Document pd = agg(DataAggregationPeriod.DAY, utc, "latitude", DAY);
            Document posd = ( pd != null ) ? pd.get(DataCompactAggregator.F_POSITION, Document.class) : null;
            check(posd != null && Long.valueOf(16).equals(pd.get(DataCompactAggregator.F_COUNT)) && Math.abs(posd.getDouble(DataCompactPosition.F_DISTANCE) - 1000) < 15
                    && Boolean.FALSE.equals(posd.get(DataCompactPosition.F_STILL)), "daily position from the raw values (16 positions, ~1 km)");
            Document fd = agg(DataAggregationPeriod.DAY, utc, "flag", DAY);
            check(fd != null && DataCompactValues.MODE_SLOTS.equals(fd.get(DataCompactValues.F_MODE)) && Long.valueOf(15 * M).equals(fd.get(DataCompactValues.F_SLOT_MS)),
                    "daily slots of 15 minutes");
            Document sd = agg(DataAggregationPeriod.DAY, utc, "state", DAY);
            check(sd != null && sd.getList(DataCompactValues.F_SEGMENTS, Document.class).size() == 3, "daily changes");
            commonTestsService.success("[data] Compact daily aggregation verified");

            // ------------------------------------------------------------------
            // Query of the compacted values (hourly resolution) and the same values computed on the fly
            Device ud = devicesRepository.findOneDeviceById(utc.getId());
            DataAggregatedQueryService.Result q = dataAggregatedQueryService.read(ud, fam, fam.getDataStruct(), DataAggregationPeriod.HOUR, H0, H0 + 2 * H - 1, Now.NowUtcMs());
            List<DataPointResponseItf> qs = q.points().get("state");
            check(q.provisionalFromMs() == null && qs.size() == 3 && qs.get(0).getT() == H0 + 5 * M && Long.valueOf(H0 + 15 * M).equals(qs.get(0).getTo())
                    && "open".equals(qs.get(0).getV()) && Long.valueOf(2).equals(qs.get(0).getN()) && "closed".equals(qs.get(1).getV()), "query: one point per segment (t, to, n)");
            List<DataPointResponseItf> qm = q.points().get("mode");
            check(qm.size() == 2 && Long.valueOf(1).equals(qm.get(0).getV()) && Long.valueOf(2).equals(qm.get(1).getV()), "query: encrypted segments decrypted and typed");
            check(List.of("a", "b").equals(q.points().get("tags").get(0).getV()), "query: array segments");
            List<DataPointResponseItf> qf = q.points().get("flag");
            check(qf.size() == 60 && Boolean.TRUE.equals(qf.get(0).getApprox()) && qf.get(0).getT() == H0 + H && Long.valueOf(H0 + H + M).equals(qf.get(0).getTo()),
                    "query: slots as approximate points of 1 minute");
            List<DataPointResponseItf> qla = q.points().get("latitude"), qlo = q.points().get("longitude");
            check(qla.size() == 4 && qlo.size() == 4 && qla.get(0).getT() == qlo.get(0).getT() && Double.valueOf(LON).equals(qlo.get(0).getV())
                    && Math.abs(((Number) qla.get(3).getV()).doubleValue() - (LAT + 0.00899322)) < 1e-6, "query: latitude / longitude from the tracks");
            check(q.points().get("accuracy").size() == 2 && Long.valueOf(6).equals(q.points().get("accuracy").get(0).getN()), "query: accuracy field gives the radius95 of each hour");
            check(Double.valueOf(45.0).equals(q.points().get("home_lat").get(0).getV()) && Double.valueOf(5.0).equals(q.points().get("home_lon").get(0).getV()),
                    "query: encrypted position decrypted");
            // Kolkata has a value in the hour before H0: aggregated too, so the stored hours cover all the values
            aggregate(DataAggregationPeriod.HOUR, H0 - H, false);
            List<String> all = fam.getDataStruct().stream().map(DevFamilyField::getName).toList();
            for ( Device dv : List.of(ud, devicesRepository.findOneDeviceById(kol.getId())) ) {
                for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
                    DataAggregatedQueryService.Result st2 = dataAggregatedQueryService.read(dv, fam, fam.getDataStruct(), p, DAY - DataAggregationClock.DAY_MS, DAY + 2 * DataAggregationClock.DAY_MS, Now.NowUtcMs());
                    DataAggregatedQueryService.Result lv = dataAggregatedQueryService.readLive(dv, fam, fam.getDataStruct(), p, DAY - DataAggregationClock.DAY_MS, DAY + 2 * DataAggregationClock.DAY_MS);
                    String diff = DataQueryTestTools.diff(st2, lv, all);
                    if ( diff != null ) commonTestsService.error("[data] compact {} stored vs on the fly: {}", p.getValue(), diff);
                    check(DataQueryTestTools.count(st2, all) > 0 && diff == null, "compact " + dv.getTimezone() + " " + p.getValue() + ": stored identical to the on the fly computation");
                }
            }
            commonTestsService.success("[data] Compact values query verified, same values computed on the fly");

            // ------------------------------------------------------------------
            // Replay: no duplicate; stop requested
            aggregate(DataAggregationPeriod.HOUR, H0, false);
            long n = mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COMPACT, DataAggregationPeriod.HOUR))
                    .countDocuments(new Document(DataRawValue.F_META_DEVICE_ID, utc.getId()).append(DataRawValue.F_TIME, new Date(H0)));
            check(n == 5, "replayed hour identical, no duplicate (5 fields: position, encrypted position, state, mode, tags)");
            try {
                aggregate(DataAggregationPeriod.HOUR, H0, true);
                check(false, "stop request ignored");
            } catch (ITParseException x) {
                check("data-aggr-job-interrupted".equals(x.getMessage()), "aggregation stopped on request");
            }
            commonTestsService.success("[data] Compact aggregation replay and stop verified");
        } finally {
            cleanTests();
        }
    }

    // ==========================
    // Helpers

    protected void check(boolean ok, String label) throws ITParseException {
        if ( ok ) return;
        commonTestsService.error("[data] Compact aggregation test failed: {}", label);
        throw new ITParseException("[data] compact aggregation test failed: " + label);
    }

    protected DevFamilyField field(String name, DeviceFamilyFieldType type, DeviceFamilyFieldUnit unit, boolean array, boolean encrypted) {
        DevFamilyField f = new DevFamilyField();
        f.setName(name);
        f.setDescription(name + " test field");
        f.setType(type);
        f.setIsArray(array);
        f.setUnit(unit);
        f.setAggregation(DeviceFamilyAggregation.COMPACT);
        f.setEncrypted(encrypted);
        return f;
    }

    protected Device device(String timezone, String familyId) {
        Device d = Device.newDevice("test-data-compact");
        d.setName(TEST_DEVICE_NAME);
        d.setDevState(DeviceState.OPEN);
        d.setTimezone(timezone);
        d.setFamilyId(familyId);
        return devicesRepository.save(d);
    }

    /**
     * Store the values of one frame given by its aggregation time (local time of the device): name, value pairs
     */
    protected void store(Device d, long aggrTime, boolean encrypted, boolean array, DeviceFamilyFieldType type, Object... nameValues) throws ITParseException {
        // Real time of the local time: the offset of these dates is constant (no daylight saving time change)
        long offset = Device.toAggregationTimeMs(aggrTime, d.getTimezone()) - aggrTime;
        ArrayList<DataStorePoint> pts = new ArrayList<>();
        for ( int i = 0 ; i + 1 < nameValues.length ; i += 2 ) {
            DataStorePoint p = DataStorePoint.of((String) nameValues[i], type, DeviceFamilyAggregation.COMPACT, nameValues[i + 1]).at(aggrTime - offset);
            if ( encrypted ) p.encrypted();
            if ( array ) p.asArray();
            pts.add(p);
        }
        dataStoreService.store(d, pts);
    }

    /**
     * Aggregate a period as the framework does: previous results removed, then aggregated
     */
    protected void aggregate(DataAggregationPeriod p, long from, boolean stop) throws ITParseException {
        dataAggregationMongoTarget.deletePeriod(DataCollection.COMPACT, p, from, from + p.getDurationMs());
        dataCompactAggregator.aggregate(new DataAggregationContext("test", p, DataCollection.COMPACT, from, from + p.getDurationMs(),
                false, dataAggregationMongoTarget, () -> stop));
    }

    protected Document agg(DataAggregationPeriod p, Device d, String name, long start) {
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COMPACT, p))
                .find(new Document(DataRawValue.F_META_DEVICE_ID, d.getId()).append(DataRawValue.F_META_NAME, name)
                        .append(DataRawValue.F_TIME, new Date(start))).first();
    }

    protected String clear(Device d, Object stored) {
        return dataStoreService.decryptToString(dataStoreService.getKeyedDevice(d.getId()), stored);
    }
}
