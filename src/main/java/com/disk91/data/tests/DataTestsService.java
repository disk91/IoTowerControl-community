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

import com.disk91.capture.drivers.standard.DefaultProcessorForPivot;
import com.disk91.capture.interfaces.AbstractProtocol;
import com.disk91.capture.interfaces.CaptureDataPivot;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.EncryptionHelper;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITOverQuotaException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.data.api.interfaces.DataDeviceValuesResponseItf;
import com.disk91.data.api.interfaces.DataFieldResponseItf;
import com.disk91.data.api.interfaces.DataRowResponseItf;
import com.disk91.data.interfaces.DataCollection;
import com.disk91.data.interfaces.DataResolution;
import com.disk91.data.interfaces.DataStorePoint;
import com.disk91.data.interfaces.DataStoreValue;
import com.disk91.data.services.DataStoreService;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataDecodedProcessor;
import com.disk91.data.services.DataQueryService;
import com.disk91.data.services.DataFileStore;
import com.disk91.data.services.DataAggregationMongoTarget;
import com.disk91.data.interfaces.DataAggregatedValue;
import com.disk91.data.interfaces.DataAggregationClock;
import com.disk91.data.interfaces.DataAggregationPeriod;
import java.nio.file.Files;
import java.nio.file.Path;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyDecoderType;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import com.disk91.devices.interfaces.DeviceFamilyScope;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.repositories.DeviceFamilyRepository;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.devices.services.DeviceCache;
import com.disk91.devices.services.DeviceFamilyCache;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCache;
import com.disk91.users.services.UsersRolesCache;
import com.disk91.users.tests.UsersTestsService;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.UUID;

/**
 * Functional tests of the decoded data processor and of the data query
 */
@Service
public class DataTestsService {

    protected static final String TEST_DEVICE_NAME = "Test Device for Data";
    protected static final String TEST_FAMILY_NAME = "ITC Test Data Family";
    protected static final long HOUR = 3_600_000L;

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected DataDecodedProcessor dataDecodedProcessor;

    @Autowired
    protected DataQueryService dataQueryService;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DefaultProcessorForPivot defaultProcessorForPivot;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataFileStore dataFileStore;

    @Autowired
    protected DataAggregationMongoTarget mongoTarget;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Autowired
    protected DeviceFamilyRepository deviceFamilyRepository;

    @Autowired
    protected UserCache userCache;

    @Autowired
    protected DataAggregationTestsService dataAggregationTestsService;

    @Autowired
    protected DataCounterAggregationTestsService dataCounterAggregationTestsService;

    @Autowired
    protected DataValueAggregationTestsService dataValueAggregationTestsService;

    @Autowired
    protected DataCompactAggregationTestsService dataCompactAggregationTestsService;

    @Autowired
    protected DataAggregationFileTestsService dataAggregationFileTestsService;

    // Roles of the test user before the tests, restored by the cleaning
    private ArrayList<String> savedRoles = null;

    protected void check(boolean ok, String what) throws ITParseException {
        if ( ok ) {
            commonTestsService.success("[data] {} verified", what);
        } else {
            commonTestsService.error("[data] {} check failed", what);
            throw new ITParseException("[data] " + what + " check failed");
        }
    }

    protected interface Action {
        void run() throws Exception;
    }

    protected void expectFailure(String what, Class<? extends Exception> type, String slug, Action a) throws ITParseException {
        try {
            a.run();
        } catch (Exception x) {
            if ( type.isInstance(x) && slug.equals(x.getMessage()) ) {
                commonTestsService.success("[data] {} rejected as expected ({})", what, slug);
                return;
            }
            commonTestsService.error("[data] {} failed with {} {}", what, x.getClass().getSimpleName(), x.getMessage());
            throw new ITParseException("[data] " + what + " unexpected failure");
        }
        commonTestsService.error("[data] {} has not been rejected", what);
        throw new ITParseException("[data] " + what + " not rejected");
    }

    protected DevFamilyField field(String name, DeviceFamilyFieldType type, boolean array, DeviceFamilyFieldUnit unit,
                                   DeviceFamilyAggregation aggregation, boolean mandatory, boolean encrypted) {
        DevFamilyField f = new DevFamilyField();
        f.setName(name);
        f.setDescription(name + " test field");
        f.setType(type);
        f.setIsArray(array);
        f.setUnit(unit);
        f.setAggregation(aggregation);
        f.setIsMandatory(mandatory);
        f.setEncrypted(encrypted);
        return f;
    }

    /**
     * Build a pivot of the test device with a decoded payload
     * @param deviceId - device id
     * @param timeMs - network time of the frame
     * @param json - decoded payload
     * @param encrypt - store the decoded payload encrypted (capture key) instead of base64
     * @return the pivot
     */
    protected CaptureDataPivot pivot(String deviceId, long timeMs, String json, boolean encrypt) throws ITParseException {
        CaptureDataPivot p = CaptureDataPivot.initPivot();
        p.setRxUuid(UUID.randomUUID());
        p.setRxTimestampMs(timeMs + 500);
        p.getMetadata().setDeviceId(deviceId);
        p.getMetadata().setNwkTimestamp(timeMs);
        p.setDecodedPayload( encrypt
                ? "$" + EncryptionHelper.encrypt(json, AbstractProtocol.IV, commonConfig.getEncryptionKey())
                : Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)));
        return p;
    }

    protected long countValues(String deviceId, DataCollection c, String name) {
        return mongoTemplate.count(new Query(Criteria.where(DataRawValue.F_META_DEVICE_ID).is(deviceId).and(DataRawValue.F_META_NAME).is(name)), c.getCollectionName());
    }

    protected DataFieldResponseItf fieldOf(DataDeviceValuesResponseItf r, String name) {
        return r.getFields().stream().filter(f -> f.getName().equals(name)).findFirst().orElse(null);
    }

    /**
     * Remove the test device, its data and the test family
     */
    public void cleanTests() {
        for ( Device d : devicesRepository.findAll() ) {
            if ( !TEST_DEVICE_NAME.equals(d.getName()) ) continue;
            // Raw values and aggregates
            try {
                dataStoreService.delete(d.getId());
            } catch (ITParseException x) {
                commonTestsService.error("[data] Test device data not removed: {}", x.getMessage());
            }
            deviceCache.deleteDevice(d, DeviceHistoryReason.NO_REASON);
        }
        for ( DeviceFamily f : deviceFamilyRepository.findAll() ) {
            if ( TEST_FAMILY_NAME.equals(f.getName()) ) deviceFamilyCache.deleteFamily(f);
        }
        if ( savedRoles == null ) return;
        try {
            User u = userCache.getUser(UsersTestsService.testNormalUserLogin);
            u.setRoles(savedRoles);
            userCache.saveUser(u);
            savedRoles = null;
        } catch (ITNotFoundException x) {
            commonTestsService.error("[data] Test user not found during cleaning");
        }
    }

    /**
     * Aggregated resolutions of the query API: the recent hours computed on the fly (not yet aggregated), the stored
     * aggregates (MongoDB, file of an archived month, encrypted result), day resolution, grouping, resolution errors
     */
    protected void aggregatedQueries(String login, String devId, long now, long t1, long t2, long t4) throws ITParseException, ITRightException, ITNotFoundException {
        // ---- Recent hours: after the aggregation position, computed on the fly from the raw values
        // A label older than the raw window: never returned in an aggregated resolution
        dataStoreService.store(devicesRepository.findOneDeviceById(devId), DataStorePoint.of("label", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.NONE, "old").at(now - 90 * HOUR));
        DataDeviceValuesResponseItf r = dataQueryService.getDeviceValues(login, false, devId, "temperature,door,label,pulses,status", now - 100 * HOUR, now, false, null, null);
        DataFieldResponseItf ft = fieldOf(r, "temperature");
        check(r.getResolution() == DataResolution.HOUR && r.isAvailable() && "Europe/Paris".equals(r.getTimezone())
                && r.getProvisionalFromMs() != null && r.getProvisionalFromMs() <= t1, "Period above 72h: hourly resolution, recent hours computed on the fly");
        check(ft.getAggregation() == DeviceFamilyAggregation.AVG_MIN_MAX && ft.getResolution() == DataResolution.HOUR && ft.getFromMs() == null && ft.getPoints().size() == 3
                && ft.getPoints().get(0).getT() == t1 - t1 % HOUR && Objects.equals(ft.getPoints().get(0).getV(), 21.5)
                && Objects.equals(ft.getPoints().get(0).getMin(), 21.5) && Objects.equals(ft.getPoints().get(0).getMax(), 21.5)
                && Long.valueOf(1).equals(ft.getPoints().get(0).getN()) && Objects.equals(ft.getPoints().get(2).getV(), 24.0), "Hourly average with min / max and count");
        DataFieldResponseItf fla = fieldOf(r, "label");
        check(fla.getAggregation() == DeviceFamilyAggregation.NONE && fla.getResolution() == DataResolution.RAW && Long.valueOf(now - 72 * HOUR).equals(fla.getFromMs())
                && fla.getPoints().size() == 1 && fla.getPoints().getFirst().getT() == t1 && "ok".equals(fla.getPoints().getFirst().getV()),
                "Field never aggregated: received values of the last 72 hours of the period only");
        DataDeviceValuesResponseItf rl = dataQueryService.getDeviceValues(login, false, devId, "label", now - 100 * HOUR, now - 4 * HOUR, false, "day", null);
        check(fieldOf(rl, "label").getPoints().isEmpty() && Long.valueOf(now - 76 * HOUR).equals(fieldOf(rl, "label").getFromMs()),
                "Field never aggregated: nothing before the raw window of the period");
        DataFieldResponseItf fdo = fieldOf(r, "door");
        check(fdo.getPoints().size() == 2 && Boolean.FALSE.equals(fdo.getPoints().get(0).getV()) && Boolean.TRUE.equals(fdo.getPoints().get(1).getV()), "Last value of each hour");
        check(Long.valueOf(0).equals(fieldOf(r, "pulses").getPoints().get(0).getV()) && fieldOf(r, "status").getPoints().size() == 3
                && Long.valueOf(2).equals(fieldOf(r, "status").getPoints().get(2).getV()), "Counter increase, integer last values");
        r = dataQueryService.getDeviceValues(login, false, devId, "temperature,door", now - 100 * HOUR, now, true, null, null);
        check(r.getRows().size() == 3 && r.getRows().getFirst().getV().size() == 2 && r.getRows().get(2).getV().size() == 1, "Hourly values grouped by period");
        r = dataQueryService.getDeviceValues(login, false, devId, "temperature", now - 100 * HOUR, now, false, "day", null);
        long n = 0;
        for ( var p : fieldOf(r, "temperature").getPoints() ) n += p.getN();
        check(r.getResolution() == DataResolution.DAY && n == 3, "Coarser resolution requested: daily values");
        expectFailure("Resolution finer than the period", ITParseException.class, "data-query-resolution-too-fine", () ->
                dataQueryService.getDeviceValues(login, false, devId, null, now - 100 * HOUR, now, false, "raw", null));
        expectFailure("Unknown resolution", ITParseException.class, "data-query-resolution-invalid", () ->
                dataQueryService.getDeviceValues(login, false, devId, null, null, null, false, "minute", null));

        // ---- Stored aggregates 20 days ago: MongoDB (one encrypted), archived month file
        Device dev = devicesRepository.findOneDeviceById(devId);
        long a = DataAggregationClock.floor(Device.toAggregationTimeMs(now - 20 * 24 * HOUR, "Europe/Paris"), DataAggregationPeriod.HOUR);
        mongoTarget.store(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, List.of(DataAggregatedValue.of(devId, "temperature", a)
                .with("count", 4L).with("sum", 80.0).with("min", 18.0).with("max", 22.0).with("avg", 20.0)));
        mongoTarget.store(DataCollection.COUNTER, DataAggregationPeriod.HOUR, List.of(DataAggregatedValue.of(devId, "pulses", a)
                .with("increase", dataStoreService.encryptScalar(dev, 7L)).with("last", dataStoreService.encryptScalar(dev, 127L))
                .with("count", 3L).with("encrypted", true)));
        Path previousRoot = dataFileStore.getRoot();
        Path dir = null;
        try {
            dir = Files.createTempDirectory("itc-data-query");
            dataFileStore.setRoot(dir);
            dataFileStore.write(devId, DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, DataFileStore.monthOf(a - HOUR), List.of(
                    DataAggregatedValue.of(devId, "door", a - HOUR).with("first", false).with("last", true).with("count", 2L)));
            r = dataQueryService.getDeviceValues(login, false, devId, "temperature,pulses,door", now - 25 * 24 * HOUR, now, false, null, null);
            long ta = DataAggregationClock.realTimeMs(a, "Europe/Paris");
            var pt = fieldOf(r, "temperature").getPoints().getFirst();
            check(r.getResolution() == DataResolution.HOUR && pt.getT() == ta && Objects.equals(pt.getV(), 20.0) && Objects.equals(pt.getMin(), 18.0)
                    && Objects.equals(pt.getMax(), 22.0) && Long.valueOf(4).equals(pt.getN()), "Stored hourly aggregate (MongoDB)");
            var pp = fieldOf(r, "pulses").getPoints().getFirst();
            check(pp.getT() == ta && Long.valueOf(7).equals(pp.getV()), "Encrypted stored aggregate decrypted");
            var pd = fieldOf(r, "door").getPoints().getFirst();
            check(pd.getT() == ta - HOUR && Boolean.TRUE.equals(pd.getV()), "Aggregate of an archived month read from its file");
        } catch (java.io.IOException x) {
            throw new ITParseException("[data] query test directory can't be created");
        } finally {
            dataFileStore.setRoot(previousRoot);
            if ( dir != null ) {
                try ( var s = Files.walk(dir) ) {
                    for ( Path f : s.sorted(java.util.Comparator.reverseOrder()).toList() ) Files.deleteIfExists(f);
                } catch (java.io.IOException ignored) {
                    // Temporary directory
                }
            }
        }
        commonTestsService.success("[data] Aggregated resolutions of the query (on the fly, MongoDB, files, encrypted) verified");
    }

    /**
     * Run the data module tests
     * @throws ITParseException - on the first failure
     */
    public void runTests() throws ITParseException {
        commonTestsService.info("[data] Decoded data processor and data query");
        cleanTests();
        String login = UsersTestsService.testNormalUserLogin;
        long now = Now.NowUtcMs();

        // Family with all the field kinds
        DeviceFamily fam = DeviceFamily.newDeviceFamily(login, DeviceFamilyScope.PERSONAL, now);
        fam.setName(TEST_FAMILY_NAME);
        fam.setDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.OBJECT));
        fam.getDataStruct().add(field("temperature", DeviceFamilyFieldType.DOUBLE, false, DeviceFamilyFieldUnit.CELSIUS, DeviceFamilyAggregation.AVG_MIN_MAX, false, false));
        fam.getDataStruct().add(field("humidity", DeviceFamilyFieldType.INTEGER, false, DeviceFamilyFieldUnit.PERCENT, DeviceFamilyAggregation.AVG_MIN_MAX, false, false));
        fam.getDataStruct().add(field("door", DeviceFamilyFieldType.BOOLEAN, false, DeviceFamilyFieldUnit.NONE, DeviceFamilyAggregation.LAST, false, false));
        fam.getDataStruct().add(field("label", DeviceFamilyFieldType.STRING, false, DeviceFamilyFieldUnit.NONE, DeviceFamilyAggregation.NONE, false, false));
        fam.getDataStruct().add(field("code", DeviceFamilyFieldType.STRING, false, DeviceFamilyFieldUnit.NONE, DeviceFamilyAggregation.NONE, false, true));
        fam.getDataStruct().add(field("levels", DeviceFamilyFieldType.INTEGER, true, DeviceFamilyFieldUnit.COUNT, DeviceFamilyAggregation.NONE, false, false));
        fam.getDataStruct().add(field("pulses", DeviceFamilyFieldType.INTEGER, false, DeviceFamilyFieldUnit.COUNT, DeviceFamilyAggregation.COUNTER, false, false));
        fam.getDataStruct().add(field("status", DeviceFamilyFieldType.INTEGER, false, DeviceFamilyFieldUnit.NONE, DeviceFamilyAggregation.LAST, true, false));
        fam = deviceFamilyCache.saveFamily(fam);

        // Device of the family, without data key (created before the encryption support), not in a user group
        Device dev = Device.newDevice("test-data-module");
        dev.setName(TEST_DEVICE_NAME);
        dev.setDevState(DeviceState.OPEN);
        dev.setFamilyId(fam.getId());
        dev.setTimezone("Europe/Paris");
        dev.setDataEncryptionKey(null);
        dev = devicesRepository.save(dev);
        final String devId = dev.getId();
        long t1 = now - 3 * HOUR, t2 = now - 2 * HOUR, t4 = now - HOUR;

        try {
            // ---- Processor
            int n = dataDecodedProcessor.processPivot(pivot(devId, t1,
                    "{\"temperature\":21.5,\"humidity\":45,\"door\":false,\"label\":\"ok\",\"code\":\"A1B2\",\"levels\":[1,2,3],\"pulses\":120,\"status\":0,\"other\":5}", false));
            check(n == 8, "All the family fields extracted, unknown field ignored");
            check(countValues(devId, DataCollection.CALCULATION, "temperature") == 1 && countValues(devId, DataCollection.CALCULATION, "humidity") == 1
                    && countValues(devId, DataCollection.FIRST_LAST, "door") == 1 && countValues(devId, DataCollection.NONE, "label") == 1
                    && countValues(devId, DataCollection.COUNTER, "pulses") == 1 && countValues(devId, DataCollection.FIRST_LAST, "status") == 1,
                    "Values stored in the collection of their aggregation");
            Document code = mongoTemplate.findOne(new Query(Criteria.where(DataRawValue.F_META_DEVICE_ID).is(devId).and(DataRawValue.F_META_NAME).is("code")), Document.class, DataCollection.NONE.getCollectionName());
            Document temp = mongoTemplate.findOne(new Query(Criteria.where(DataRawValue.F_META_DEVICE_ID).is(devId).and(DataRawValue.F_META_NAME).is("temperature")), Document.class, DataCollection.CALCULATION.getCollectionName());
            Device stored = devicesRepository.findOneDeviceById(devId);
            check(code != null && code.get(DataRawValue.F_ENCRYPTED_VALUE) instanceof String ev && !"A1B2".equals(ev) && !code.containsKey(DataRawValue.F_VALUE)
                    && stored.hasDataEncryptionKey(), "Encrypted field stored encrypted, device key created");
            check(temp != null && Objects.equals(temp.get(DataRawValue.F_VALUE), 21.5) && temp.getDate(DataRawValue.F_TIME).getTime() == t1
                    && temp.getDate(DataRawValue.F_AGGREGATION_TIME).getTime() == Device.toAggregationTimeMs(t1, "Europe/Paris")
                    && !temp.containsKey("_class") && temp.keySet().size() == 5, "Native value, time and aggregation time stored, nothing else");
            Document tsInfo = mongoTemplate.getDb().listCollections().filter(new Document("name", DataCollection.CALCULATION.getCollectionName())).first();
            check(tsInfo != null && "timeseries".equals(tsInfo.getString("type")), "Data stored in a time series collection");

            n = dataDecodedProcessor.processPivot(pivot(devId, t2,
                    "{\"temperature\":\"22.5\",\"humidity\":48.0,\"door\":1,\"code\":\"C3D4\",\"levels\":7,\"status\":1}", true));
            check(n == 6, "Encrypted decoded payload and tolerant conversions");
            check(dataDecodedProcessor.processPivot(pivot(devId, now - 90 * 60_000L, "{\"temperature\":23.0}", false)) == 0, "Frame without a mandatory field rejected");
            CaptureDataPivot failed = pivot(devId, now - 80 * 60_000L, "{\"temperature\":23.0,\"status\":1}", false);
            failed.setNwkStatus(CaptureDataPivot.NetworkStatus.NWK_STATUS_FAILURE);
            check(dataDecodedProcessor.processPivot(failed) == 0, "Frame in network failure ignored");
            // Through the pivot processor chain: the processor is registered with id 0
            defaultProcessorForPivot.process(pivot(devId, t4, "{\"temperature\":24.0,\"humidity\":\"wet\",\"status\":2}", false));
            check(countValues(devId, DataCollection.CALCULATION, "temperature") == 3 && countValues(devId, DataCollection.CALCULATION, "humidity") == 2,
                    "Processor registered in the pivot chain, invalid optional value ignored");

            // ---- Rights and parameters
            expectFailure("Data without device read role", ITRightException.class, "dev-device-forbidden", () ->
                    dataQueryService.getDeviceValues(login, false, devId, null, null, null, false, null, null));
            // Device in the user group, the user still needs the device read role
            Device d = devicesRepository.findOneDeviceById(devId);
            d.associateToUserGroup(login);
            devicesRepository.save(d);
            deviceCache.flushDevice(devId);
            User u = userCache.getUser(login);
            savedRoles = new ArrayList<>(u.getRoles());
            u.getRoles().remove(UsersRolesCache.StandardRoles.ROLE_DEVICE_READ.getRoleName());
            userCache.saveUser(u);
            expectFailure("Data of a device of the user group without device read role", ITRightException.class, "dev-device-forbidden", () ->
                    dataQueryService.getDeviceValues(login, false, devId, null, null, null, false, null, null));
            u = userCache.getUser(login);
            u.addRole(UsersRolesCache.StandardRoles.ROLE_DEVICE_READ);
            userCache.saveUser(u);
            expectFailure("Data of an unknown device", ITNotFoundException.class, "dev-device-not-found", () ->
                    dataQueryService.getDeviceValues(login, true, "000000000000000000000000", null, null, null, false, null, null));
            expectFailure("Data with an unknown field", ITParseException.class, "data-query-field-unknown", () ->
                    dataQueryService.getDeviceValues(login, false, devId, "temperature,pressure", null, null, false, null, null));
            expectFailure("Data with an invalid field name", ITParseException.class, "data-query-field-invalid", () ->
                    dataQueryService.getDeviceValues(login, false, devId, "{\"$ne\":1}", null, null, false, null, null));
            expectFailure("Data with an invalid period", ITParseException.class, "data-query-period-invalid", () ->
                    dataQueryService.getDeviceValues(login, false, devId, null, now, now - HOUR, false, null, null));

            // ---- Query, all the fields, the device is in the user group (device read)
            DataDeviceValuesResponseItf r = dataQueryService.getDeviceValues(login, false, devId, null, null, null, false, null, null);
            DataFieldResponseItf ft = fieldOf(r, "temperature");
            check(r.getResolution() == DataResolution.RAW && r.isAvailable() && !r.isTruncated() && r.getFields().size() == 8
                    && r.getFields().getFirst().getName().equals("temperature"), "Raw values of all the family fields");
            check(ft.getDisplay().equals(DataFieldResponseItf.DISPLAY_CHART) && ft.getPoints().size() == 3
                    && ft.getPoints().get(0).getT() == t1 && Objects.equals(ft.getPoints().get(0).getV(), 21.5)
                    && Objects.equals(ft.getPoints().get(1).getV(), 22.5) && ft.getPoints().get(2).getT() == t4, "Numeric values with their timestamp, oldest first");
            DataFieldResponseItf fc = fieldOf(r, "code");
            DataFieldResponseItf fl = fieldOf(r, "levels");
            DataFieldResponseItf fd = fieldOf(r, "door");
            check(fc.getPoints().size() == 2 && "A1B2".equals(fc.getPoints().get(0).getV()) && "C3D4".equals(fc.getPoints().get(1).getV()), "Encrypted values returned in clear");
            check(fl.getDisplay().equals(DataFieldResponseItf.DISPLAY_LIST) && fl.getPoints().size() == 2
                    && List.of(1L, 2L, 3L).equals(fl.getPoints().get(0).getV()) && List.of(7L).equals(fl.getPoints().get(1).getV()), "Array values");
            check(fd.getDisplay().equals(DataFieldResponseItf.DISPLAY_LIST) && Boolean.FALSE.equals(fd.getPoints().get(0).getV())
                    && Boolean.TRUE.equals(fd.getPoints().get(1).getV()), "Boolean values");
            check(fieldOf(r, "humidity").getPoints().size() == 2 && Objects.equals(fieldOf(r, "humidity").getPoints().get(1).getV(), 48L), "Integer values");

            // ---- Grouped by timestamp
            r = dataQueryService.getDeviceValues(login, false, devId, "door,temperature", null, null, true, null, null);
            List<DataRowResponseItf> rows = r.getRows();
            check(r.isGrouped() && r.getFields().size() == 2 && r.getFields().getFirst().getName().equals("temperature")
                    && r.getFields().getFirst().getPoints().isEmpty() && rows.size() == 3
                    && rows.getFirst().getT() == t1 && rows.getFirst().getV().size() == 2 && rows.get(2).getV().size() == 1
                    && Objects.equals(rows.get(2).getV().get("temperature"), 24.0), "Values grouped by timestamp");

            // ---- Period selection
            r = dataQueryService.getDeviceValues(login, false, devId, "temperature", t2 - 1000, t2 + 1000, false, null, null);
            check(fieldOf(r, "temperature").getPoints().size() == 1, "Period limits");
            aggregatedQueries(login, devId, now, t1, t2, t4);

            // ---- Data store, used by custom services (computed data, other sources)
            Device sd = devicesRepository.findOneDeviceById(devId);
            long t5 = now - 30 * 60_000L;
            int stored5 = dataStoreService.store(sd, List.of(
                    DataStorePoint.of("dewPoint", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, 12.4).at(t5),
                    DataStorePoint.of("alarms", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.COUNT, 2).at(t5),
                    DataStorePoint.of("secret", DeviceFamilyFieldType.STRING, null, "S3").at(t5).encrypted()
            ));
            Document dew = mongoTemplate.findOne(new Query(Criteria.where(DataRawValue.F_META_DEVICE_ID).is(devId).and(DataRawValue.F_META_NAME).is("dewPoint")), Document.class, DataCollection.CALCULATION.getCollectionName());
            Document sec = mongoTemplate.findOne(new Query(Criteria.where(DataRawValue.F_META_DEVICE_ID).is(devId).and(DataRawValue.F_META_NAME).is("secret")), Document.class, DataCollection.NONE.getCollectionName());
            check(stored5 == 3 && countValues(devId, DataCollection.COUNT, "alarms") == 1
                    && dew != null && Objects.equals(dew.get(DataRawValue.F_VALUE), 12.4)
                    && dew.getDate(DataRawValue.F_AGGREGATION_TIME).getTime() == Device.toAggregationTimeMs(t5, "Europe/Paris")
                    && sec != null && sec.get(DataRawValue.F_ENCRYPTED_VALUE) instanceof String && !sec.containsKey(DataRawValue.F_VALUE),
                    "Store: custom points routed by aggregation, aggregation time added, encrypted value");
            HashMap<String, Object> fv = new HashMap<>();
            fv.put("temperature", 25.5);
            fv.put("code", "E5F6");
            fv.put("label", null);
            check(dataStoreService.storeFamilyValues(sd, fam, t5, fv) == 2, "Store: values described by the device family");
            r = dataQueryService.getDeviceValues(login, false, devId, "temperature,code", null, null, false, null, null);
            check(fieldOf(r, "temperature").getPoints().size() == 4 && Objects.equals(fieldOf(r, "temperature").getPoints().get(3).getV(), 25.5)
                    && "E5F6".equals(fieldOf(r, "code").getPoints().get(2).getV()), "Store: stored values readable by the query API");
            final DeviceFamily sfam = fam;
            expectFailure("Store: value not matching the type, nothing stored", ITParseException.class, "data-value-invalid", () ->
                    dataStoreService.store(sd, List.of(DataStorePoint.of("okValue", DeviceFamilyFieldType.INTEGER, null, 1),
                            DataStorePoint.of("badValue", DeviceFamilyFieldType.INTEGER, null, "abc"))));
            check(countValues(devId, DataCollection.NONE, "okValue") == 0, "Store: a call with an invalid point stores nothing");
            expectFailure("Store: invalid name", ITParseException.class, "data-store-name-invalid", () ->
                    dataStoreService.store(sd, DataStorePoint.of("$bad.name", DeviceFamilyFieldType.INTEGER, null, 1)));
            expectFailure("Store: no type", ITParseException.class, "data-store-type-invalid", () ->
                    dataStoreService.store(sd, DataStorePoint.of("noType", null, null, 1)));
            expectFailure("Store: time in the future", ITParseException.class, "data-store-time-invalid", () ->
                    dataStoreService.store(sd, DataStorePoint.of("future", DeviceFamilyFieldType.INTEGER, null, 1).at(now + 2 * HOUR)));
            expectFailure("Store: no device", ITParseException.class, "data-store-device-invalid", () ->
                    dataStoreService.store(null, DataStorePoint.of("x", DeviceFamilyFieldType.INTEGER, null, 1)));
            expectFailure("Store: field not in the family", ITParseException.class, "data-store-field-unknown", () ->
                    dataStoreService.storeFamilyValues(sd, sfam, 0, Map.of("pressure", 1013)));

            // ---- Data store, read functions
            DataStoreValue last = dataStoreService.getLast(sd, "temperature", DeviceFamilyFieldType.DOUBLE, null);
            check(last.getTimeMs() == t5 && Objects.equals(last.getValue(), 25.5)
                    && last.getAggregationTimeMs() == Device.toAggregationTimeMs(t5, "Europe/Paris"), "Read: latest value");
            List<DataStoreValue> lastN = dataStoreService.getLastN(sd, "temperature", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, 2);
            check(lastN.size() == 2 && lastN.get(0).getTimeMs() == t5 && lastN.get(1).getTimeMs() == t4
                    && Objects.equals(lastN.get(1).getValue(), 24.0), "Read: last n values, most recent first, one collection");
            check(dataStoreService.getLastN(sd, "temperature", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.NONE, 2).isEmpty(),
                    "Read: aggregation given, only its collection searched");
            check(dataStoreService.getLastN(sd, "temperature", DeviceFamilyFieldType.DOUBLE, null, 10).size() == 4, "Read: last n with less values than n");
            List<DataStoreValue> between = dataStoreService.getBetween(sd, "temperature", DeviceFamilyFieldType.DOUBLE, null, t1, t2);
            check(between.size() == 2 && between.get(0).getTimeMs() == t1 && Objects.equals(between.get(0).getValue(), 21.5)
                    && between.get(1).getTimeMs() == t2, "Read: values of a period, oldest first, bounds included");
            DevFamilyField codeField = sfam.getDataStruct().stream().filter(f -> "code".equals(f.getName())).findFirst().orElseThrow();
            check("E5F6".equals(dataStoreService.getLast(sd, codeField).getValue()), "Read: encrypted value decrypted, described by the family field");
            check("E5F6".equals(dataStoreService.getLast(dev, codeField).getValue()), "Read: device read before its key creation");
            dataStoreService.store(sd, DataStorePoint.of("oldValue", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.LAST, 7).at(now - 300 * 24 * HOUR));
            DataStoreValue old = dataStoreService.getLast(sd, "oldValue", DeviceFamilyFieldType.INTEGER, null);
            check(old.getTimeMs() == now - 300 * 24 * HOUR && Objects.equals(old.getValue(), 7L), "Read: latest value far in the past (search window widened)");
            expectFailure("Read: no value", ITNotFoundException.class, "data-store-value-not-found", () ->
                    dataStoreService.getLast(sd, "nothing", DeviceFamilyFieldType.INTEGER, null));
            expectFailure("Read: invalid count", ITParseException.class, "data-store-count-invalid", () ->
                    dataStoreService.getLastN(sd, "temperature", DeviceFamilyFieldType.DOUBLE, null, 0));
            expectFailure("Read: invalid period", ITParseException.class, "data-store-period-invalid", () ->
                    dataStoreService.getBetween(sd, "temperature", DeviceFamilyFieldType.DOUBLE, null, t2, t1));
            expectFailure("Read: invalid name", ITParseException.class, "data-store-name-invalid", () ->
                    dataStoreService.getLast(sd, "{\"$ne\":1}", DeviceFamilyFieldType.DOUBLE, null));
        } catch (ITRightException | ITNotFoundException | ITOverQuotaException x) {
            commonTestsService.error("[data] Unexpected data query failure {}", x.getMessage());
            throw new ITParseException("[data] unexpected query failure " + x.getMessage());
        } finally {
            cleanTests();
        }
        dataAggregationTestsService.runTests();
        dataCounterAggregationTestsService.runTests();
        dataValueAggregationTestsService.runTests();
        dataCompactAggregationTestsService.runTests();
        dataAggregationFileTestsService.runTests();
    }
}
