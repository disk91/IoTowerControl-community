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

import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataAggregationArchiveService;
import com.disk91.data.services.DataAggregationMongoTarget;
import com.disk91.data.services.DataFileStore;
import com.disk91.data.services.DataStoreService;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.*;

/**
 * Functional tests of the archive of the aggregated data in files: readiness of a month, export (files per device,
 * MongoDB emptied, export recorded), read of a device over a period, reload in MongoDB (files removed), export again,
 * deletion of all the data of a device, retention purge. The files are written in a temporary directory, the values
 * are in 2001.
 */
@Service
public class DataAggregationFileTestsService {

    protected static final String DEV1 = "testfile-device-1";
    protected static final String DEV2 = "testfile-device-2";
    protected static final YearMonth MARCH = YearMonth.of(2001, 3);
    protected static final long H = DataAggregationClock.HOUR_MS;
    protected static final long D = DataAggregationClock.DAY_MS;

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected DataAggregationArchiveService archive;

    @Autowired
    protected DataFileStore dataFileStore;

    @Autowired
    protected DataAggregationMongoTarget mongoTarget;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataStoreService dataStoreService;

    /**
     * Remove the test values and export records
     */
    public void cleanTests() {
        Document f = new Document(DataRawValue.F_META_DEVICE_ID, new Document("$in", List.of(DEV1, DEV2)));
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COUNT, p)).deleteMany(f);
        }
        mongoTemplate.getCollection(DataCollection.COUNT.getCollectionName()).deleteMany(f);
        mongoTemplate.getCollection(DataCollection.NONE.getCollectionName()).deleteMany(f);
        mongoTemplate.getCollection(DataAggregationArchiveService.EXPORTS_COLLECTION).deleteMany(new Document("month", new Document("$regex", "^2001-")));
        archive.refreshExported();
    }

    /**
     * Run the archive tests
     * @throws ITParseException - on the first failure
     */
    public void runTests() throws ITParseException {
        commonTestsService.info("[data] Aggregated data files (export, read, reload, purge)");
        Path previousRoot = dataFileStore.getRoot();
        Path dir;
        try {
            dir = Files.createTempDirectory("itc-data-files");
        } catch (IOException x) {
            throw new ITParseException("[data] files test directory can't be created");
        }
        cleanTests();
        try {
            check(dataFileStore.setRoot(dir) && archive.isExportEnabled(), "files directory available");
            long m0 = DataFileStore.monthStartMs(MARCH);
            long end = DataFileStore.monthStartMs(MARCH.plusMonths(1));

            // March: 3 hours and 2 days for DEV1, 1 hour and 1 day for DEV2; April: one hour (not exported)
            mongoTarget.store(DataCollection.COUNT, DataAggregationPeriod.HOUR, List.of(
                    count(DEV1, "press", m0 + 10 * H, 3), count(DEV1, "press", m0 + 11 * H, 5), count(DEV1, "door", m0 + 10 * H, 1),
                    count(DEV2, "press", m0 + 20 * D, 7), count(DEV1, "press", end + H, 9)));
            mongoTarget.store(DataCollection.COUNT, DataAggregationPeriod.DAY, List.of(
                    count(DEV1, "press", m0, 8), count(DEV1, "door", m0, 1), count(DEV2, "press", m0 + 20 * D, 7)));

            // ------------------------------------------------------------------
            // Readiness: oldest month with values, complete when the positions passed it + the export delay
            check(MARCH.equals(archive.nextExportable(DataCollection.COUNT, end, end + D)), "oldest complete month exportable");
            check(archive.nextExportable(DataCollection.COUNT, end, end - D) == null, "month not exported before the delay");
            commonTestsService.success("[data] Aggregated data files readiness verified");

            // ------------------------------------------------------------------
            // Export: one file per device and period, MongoDB emptied, export recorded
            long n = archive.exportMonth(DataCollection.COUNT, MARCH);
            check(n == 7, "7 values exported");
            Path f1 = dataFileStore.file(DEV1, DataCollection.COUNT, DataAggregationPeriod.HOUR, MARCH);
            check(Files.isRegularFile(f1) && Files.isRegularFile(dataFileStore.file(DEV1, DataCollection.COUNT, DataAggregationPeriod.DAY, MARCH))
                    && Files.isRegularFile(dataFileStore.file(DEV2, DataCollection.COUNT, DataAggregationPeriod.HOUR, MARCH)), "files per device, method, period and month");
            check(f1.toString().contains("/aggr/") && f1.toString().endsWith("/" + DEV1 + "/count/hour/2001/2001-03.jsonl.gz"), "file layout");
            check(mongoCount(DataAggregationPeriod.HOUR, m0, end) == 0 && mongoCount(DataAggregationPeriod.DAY, m0, end) == 0, "month removed from MongoDB");
            check(mongoCount(DataAggregationPeriod.HOUR, end, end + D) == 1, "next month kept in MongoDB");
            check(archive.isExported(DataCollection.COUNT, m0 + 10 * H) && !archive.isExported(DataCollection.COUNT, end + H), "month recorded as exported");
            archive.refreshExported();
            check(archive.isExported(DataCollection.COUNT, m0), "export record persisted");
            commonTestsService.success("[data] Aggregated data files export verified");

            // ------------------------------------------------------------------
            // Read of a device over a period
            ArrayList<DataAggregatedValue> r = new ArrayList<>();
            dataFileStore.read(DEV1, DataCollection.COUNT, DataAggregationPeriod.HOUR, m0 + 10 * H, m0 + 12 * H, r::add);
            check(r.size() == 3 && r.get(0).getTimeMs() == m0 + 10 * H && "door".equals(r.get(0).getName())
                    && Long.valueOf(5).equals(r.get(2).getValues().get("count")), "read of a device over a period, sorted, types kept");
            commonTestsService.success("[data] Aggregated data files read verified");

            // ------------------------------------------------------------------
            // Reload (replay of an exported month): back in MongoDB, files removed, record removed
            long loaded = archive.reloadMonth(DataCollection.COUNT, MARCH);
            check(loaded == 7 && mongoCount(DataAggregationPeriod.HOUR, m0, end) == 4 && mongoCount(DataAggregationPeriod.DAY, m0, end) == 3, "month loaded back in MongoDB");
            check(!Files.exists(f1) && !archive.isExported(DataCollection.COUNT, m0), "files and export record removed");
            check(archive.exportMonth(DataCollection.COUNT, MARCH) == 7 && Files.isRegularFile(f1), "month exported again");
            commonTestsService.success("[data] Aggregated data files reload verified");

            // ------------------------------------------------------------------
            // Deletion of a device: raw values, aggregated values in MongoDB and files, the other device untouched
            for ( String dev : List.of(DEV1, DEV2) ) {
                mongoTemplate.getCollection(DataCollection.COUNT.getCollectionName()).insertOne(raw(dev, "press", end + H, 1L));
                mongoTemplate.getCollection(DataCollection.NONE.getCollectionName()).insertOne(raw(dev, "label", end + H, "x"));
            }
            Path f2 = dataFileStore.file(DEV2, DataCollection.COUNT, DataAggregationPeriod.HOUR, MARCH);
            long removed = dataStoreService.delete(DEV1);
            check(removed == 3, "2 raw values and 1 aggregated value of the device removed");
            check(rawCount(DEV1) == 0 && rawCount(DEV2) == 2, "raw values of the device removed, other device kept");
            check(mongoCount(DEV1, DataAggregationPeriod.HOUR, m0, end + D) == 0 && mongoCount(DEV1, DataAggregationPeriod.DAY, m0, end + D) == 0, "aggregated values of the device removed");
            check(!Files.exists(f1) && !Files.exists(dataFileStore.deviceDir(DEV1)) && Files.isRegularFile(f2), "files of the device removed, other device kept");
            check(dataStoreService.delete(DEV1) == 0, "deletion done again without data");
            try {
                dataStoreService.delete("../" + DEV2);
                check(false, "invalid device id accepted for a deletion");
            } catch (ITParseException x) {
                check("data-store-device-invalid".equals(x.getMessage()) && Files.isRegularFile(f2), "invalid device id refused for a deletion");
            }
            commonTestsService.success("[data] Deletion of the data of a device verified");

            // ------------------------------------------------------------------
            // Retention: 2001 is older than 10 years
            check(archive.purge(Now.NowUtcMs(), true) >= 2 && !Files.exists(f2) && !archive.isExported(DataCollection.COUNT, m0), "old files and records purged");
            try {
                dataFileStore.file("../" + DEV1, DataCollection.COUNT, DataAggregationPeriod.HOUR, MARCH);
                check(false, "invalid device id accepted");
            } catch (ITParseException x) {
                check("data-aggr-file-device-invalid".equals(x.getMessage()), "invalid device id refused");
            }
            commonTestsService.success("[data] Aggregated data files purge verified");
        } finally {
            cleanTests();
            dataFileStore.setRoot(previousRoot);
            try ( var s = Files.walk(dir) ) {
                for ( Path p : s.sorted(Comparator.reverseOrder()).toList() ) Files.deleteIfExists(p);
            } catch (IOException ignored) {
                // Temporary directory
            }
        }
    }

    // ==========================
    // Helpers

    protected void check(boolean ok, String label) throws ITParseException {
        if ( ok ) return;
        commonTestsService.error("[data] Aggregated data files test failed: {}", label);
        throw new ITParseException("[data] aggregated data files test failed: " + label);
    }

    protected static DataAggregatedValue count(String device, String name, long t, long n) {
        return DataAggregatedValue.of(device, name, t).with("count", n);
    }

    protected long mongoCount(DataAggregationPeriod p, long from, long to) {
        return mongoCount(null, p, from, to);
    }

    protected long mongoCount(String device, DataAggregationPeriod p, long from, long to) {
        List<String> devices = ( device == null ) ? List.of(DEV1, DEV2) : List.of(device);
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(DataCollection.COUNT, p)).countDocuments(new Document("$and", List.of(
                new Document(DataRawValue.F_META_DEVICE_ID, new Document("$in", devices)),
                new Document(DataRawValue.F_TIME, new Document("$gte", new Date(from)).append("$lt", new Date(to))))));
    }

    protected long rawCount(String device) {
        Document f = new Document(DataRawValue.F_META_DEVICE_ID, device);
        return mongoTemplate.getCollection(DataCollection.COUNT.getCollectionName()).countDocuments(f)
                + mongoTemplate.getCollection(DataCollection.NONE.getCollectionName()).countDocuments(f);
    }

    protected static Document raw(String device, String name, long t, Object value) {
        return new Document(DataRawValue.F_TIME, new Date(t))
                .append(DataRawValue.F_META, new Document(DataRawValue.F_DEVICE_ID, device).append(DataRawValue.F_NAME, name))
                .append(DataRawValue.F_AGGREGATION_TIME, new Date(t))
                .append(DataRawValue.F_VALUE, value);
    }
}
