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

import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Archive of the aggregated data in files: MongoDB is a buffer, the complete months are exported in files (one per
 * device, aggregation method, period and month, DataFileStore) then removed from MongoDB.
 *
 * - Export of a month of a collection (hourly and daily values): when its hours, the first hour of the next month
 *   (start of the sequential aggregations) and its days are aggregated, plus data.aggr.file.export.delay.days days
 *   (late recalculations stay in MongoDB). Files written, export recorded (data_aggr_exports), then the month removed
 *   from MongoDB. Done again from the start after a failure: the files are replaced.
 * - Reload of an exported month: before a job (replay, recalculation) runs on a period of an exported month, the month
 *   is loaded back in MongoDB and its files removed: the aggregations always work on MongoDB, a file is never stale.
 *   The month is exported again once complete.
 * - Purge: the files older than the retention (10 years for the hours and the days by default) are removed.
 *
 * The export and the reload of a collection are run by the aggregation framework, by the instance handling both job
 * types of the collection, when none of its jobs run (DataAggregationService).
 */
@Service
public class DataAggregationArchiveService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String EXPORTS_COLLECTION = "data_aggr_exports";
    protected static final int BATCH = 5000;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataFileStore dataFileStore;

    @Autowired
    protected DataAggregationMongoTarget mongoTarget;

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected MeterRegistry meterRegistry;

    // Months exported per collection, refreshed by the scheduler and on each change
    protected final ConcurrentHashMap<DataCollection, Set<YearMonth>> exported = new ConcurrentHashMap<>();
    protected volatile long lastPurgeMs = 0;
    // Export, reload, purge and device deletion are exclusive: a deleted device can't be written again by an export
    protected final ReentrantLock archiveLock = new ReentrantLock();
    protected Counter exportCounter;
    protected Counter reloadCounter;
    protected Counter linesCounter;

    @jakarta.annotation.PostConstruct
    protected void initArchive() {
        exportCounter = Counter.builder("data_aggr_file_exports").description("[data] Months of aggregated data exported in files").register(meterRegistry);
        reloadCounter = Counter.builder("data_aggr_file_reloads").description("[data] Exported months loaded back in MongoDB").register(meterRegistry);
        linesCounter = Counter.builder("data_aggr_file_lines").description("[data] Aggregated values written in files").register(meterRegistry);
        refreshExported();
    }

    /**
     * True when new months can be exported (enabled and directory writable)
     */
    public boolean isExportEnabled() {
        return dataConfig.isDataAggrFileEnabled() && dataFileStore.isAvailable();
    }

    // ==========================
    // Exported months

    /**
     * Read the exported months from the export records
     */
    public void refreshExported() {
        try {
            HashMap<DataCollection, Set<YearMonth>> r = new HashMap<>();
            for ( Document d : mongoTemplate.getCollection(EXPORTS_COLLECTION).find() ) {
                DataCollection c = DataCollection.fromCollectionName(d.getString("collection"));
                if ( c == null || d.getString("month") == null ) continue;
                r.computeIfAbsent(c, k -> ConcurrentHashMap.newKeySet()).add(YearMonth.parse(d.getString("month")));
            }
            for ( DataCollection c : DataCollection.values() ) exported.put(c, r.getOrDefault(c, ConcurrentHashMap.newKeySet()));
        } catch (Exception x) {
            log.error("[data] Aggregated data exports can't be read: {}", x.getClass().getSimpleName());
        }
    }

    /**
     * True when the month of a period is exported in files (it must be reloaded before a job runs on it)
     * @param c - collection
     * @param periodStartMs - start of the period (aggregation time)
     * @return true when exported
     */
    public boolean isExported(DataCollection c, long periodStartMs) {
        Set<YearMonth> s = exported.get(c);
        return s != null && s.contains(DataFileStore.monthOf(periodStartMs));
    }

    /**
     * Oldest month of a collection to export: the oldest month with aggregated values in MongoDB, when it is complete
     * @param c - collection
     * @param hourPos - hourly position (start of the last aggregated hour)
     * @param dayPos - daily position (start of the last aggregated day)
     * @return the month, null when none is ready
     */
    public YearMonth nextExportable(DataCollection c, long hourPos, long dayPos) {
        if ( !isExportEnabled() || hourPos < 0 || dayPos < 0 ) return null;
        Long oldest = null;
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            Document d = mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p)).find()
                    .projection(new Document(DataRawValue.F_TIME, 1)).sort(Sorts.ascending(DataRawValue.F_TIME)).limit(1).first();
            if ( d != null && d.getDate(DataRawValue.F_TIME) != null ) {
                long t = d.getDate(DataRawValue.F_TIME).getTime();
                oldest = ( oldest == null ) ? t : Math.min(oldest, t);
            }
        }
        if ( oldest == null ) return null;
        YearMonth m = DataFileStore.monthOf(oldest);
        return isComplete(m, hourPos, dayPos, dataConfig.getDataAggrFileExportDelayDays()) ? m : null;
    }

    /**
     * True when a month can be exported: its hours and the first hour of the next month are aggregated, its days are
     * aggregated plus delayDays days
     * @param m - month
     * @param hourPos - hourly position
     * @param dayPos - daily position
     * @param delayDays - days aggregated after the month before its export
     * @return true when complete
     */
    public static boolean isComplete(YearMonth m, long hourPos, long dayPos, int delayDays) {
        long end = DataFileStore.monthStartMs(m.plusMonths(1));
        return hourPos >= end && dayPos >= end - DataAggregationClock.DAY_MS + Math.max(0, delayDays) * DataAggregationClock.DAY_MS;
    }

    // ==========================
    // Export

    /**
     * Export a month of a collection in files (hourly and daily values), record it, then remove it from MongoDB
     * @param c - collection
     * @param m - month
     * @return number of values exported
     * @throws ITParseException - file or database failure, nothing is removed from MongoDB
     */
    public long exportMonth(DataCollection c, YearMonth m) throws ITParseException {
        archiveLock.lock();
        try {
            return doExportMonth(c, m);
        } finally {
            archiveLock.unlock();
        }
    }

    protected long doExportMonth(DataCollection c, YearMonth m) throws ITParseException {
        long t0 = Now.NowUtcMs();
        long from = DataFileStore.monthStartMs(m);
        long to = DataFileStore.monthStartMs(m.plusMonths(1));
        long lines = 0;
        HashSet<String> devices = new HashSet<>();
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            lines += exportPeriod(c, p, m, from, to, devices);
        }
        try {
            mongoTemplate.getCollection(EXPORTS_COLLECTION).replaceOne(Filters.eq("_id", exportId(c, m)),
                    new Document("_id", exportId(c, m)).append("collection", c.getCollectionName()).append("month", m.toString())
                            .append("monthStartMs", from).append("exportedAt", new Date()).append("devices", (long) devices.size()).append("values", lines),
                    new com.mongodb.client.model.ReplaceOptions().upsert(true));
            exported.computeIfAbsent(c, k -> ConcurrentHashMap.newKeySet()).add(m);
            for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) mongoTarget.deletePeriod(c, p, from, to);
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            log.error("[data] Export of {} {} can't be recorded: {}", c.getCollectionName(), m, x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-file-export-failed");
        }
        exportCounter.increment();
        linesCounter.increment(lines);
        log.info("[data] Aggregated {} of {} exported in files: {} devices, {} values in {} ms", c.getCollectionName(), m, devices.size(), lines, Now.NowUtcMs() - t0);
        return lines;
    }

    /**
     * Export the values of a period type of a month: streamed sorted by device, one file per device
     */
    protected long exportPeriod(DataCollection c, DataAggregationPeriod p, YearMonth m, long from, long to, Set<String> devices) throws ITParseException {
        MongoCollection<Document> mc = mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p));
        Bson f = Filters.and(Filters.gte(DataRawValue.F_TIME, new Date(from)), Filters.lt(DataRawValue.F_TIME, new Date(to)));
        long lines = 0;
        String device = null;
        ArrayList<DataAggregatedValue> values = new ArrayList<>();
        try ( MongoCursor<Document> cur = mc.find(f)
                .sort(Sorts.ascending(DataRawValue.F_META_DEVICE_ID, DataRawValue.F_META_NAME, DataRawValue.F_TIME))
                .allowDiskUse(true).batchSize(BATCH).iterator() ) {
            while ( cur.hasNext() ) {
                DataAggregatedValue v = DataAggregationMongoTarget.toValue(cur.next());
                if ( v == null || v.getDeviceId() == null || v.getName() == null ) continue;
                if ( !v.getDeviceId().equals(device) ) {
                    if ( device != null ) lines += writeDevice(device, c, p, m, values, devices);
                    device = v.getDeviceId();
                    values = new ArrayList<>();
                }
                values.add(v);
            }
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            log.error("[data] Aggregated {} {} of {} can't be read for the export: {}", p.getValue(), c.getCollectionName(), m, x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-file-export-failed");
        }
        if ( device != null ) lines += writeDevice(device, c, p, m, values, devices);
        return lines;
    }

    protected int writeDevice(String device, DataCollection c, DataAggregationPeriod p, YearMonth m, List<DataAggregatedValue> values, Set<String> devices)
            throws ITParseException {
        try {
            int n = dataFileStore.write(device, c, p, m, values);
            devices.add(device);
            return n;
        } catch (ITParseException x) {
            // An invalid device id is skipped (logged), a write failure stops the export
            if ( "data-aggr-file-device-invalid".equals(x.getMessage()) ) return 0;
            throw x;
        }
    }

    // ==========================
    // Reload

    /**
     * Load an exported month back in MongoDB (hourly and daily values), then remove its files and its export record.
     * Can be run again after a failure: the month is first removed from MongoDB.
     * @param c - collection
     * @param m - month
     * @return number of values loaded
     * @throws ITParseException - file or database failure
     */
    public long reloadMonth(DataCollection c, YearMonth m) throws ITParseException {
        archiveLock.lock();
        try {
            return doReloadMonth(c, m);
        } finally {
            archiveLock.unlock();
        }
    }

    protected long doReloadMonth(DataCollection c, YearMonth m) throws ITParseException {
        long t0 = Now.NowUtcMs();
        long from = DataFileStore.monthStartMs(m);
        long to = DataFileStore.monthStartMs(m.plusMonths(1));
        long lines = 0;
        HashMap<DataAggregationPeriod, List<String>> files = new HashMap<>();
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            mongoTarget.deletePeriod(c, p, from, to);
            List<String> devices = dataFileStore.devicesWith(c, p, m);
            files.put(p, devices);
            ArrayList<DataAggregatedValue> batch = new ArrayList<>();
            for ( String d : devices ) {
                dataFileStore.read(d, c, p, m, batch::add);
                if ( batch.size() >= BATCH ) {
                    lines += mongoTarget.store(c, p, batch);
                    batch.clear();
                }
            }
            lines += mongoTarget.store(c, p, batch);
        }
        // Loaded: the files and the export record are removed, the month is in MongoDB again
        for ( Map.Entry<DataAggregationPeriod, List<String>> e : files.entrySet() ) {
            for ( String d : e.getValue() ) dataFileStore.delete(d, c, e.getKey(), m);
        }
        try {
            mongoTemplate.getCollection(EXPORTS_COLLECTION).deleteOne(Filters.eq("_id", exportId(c, m)));
        } catch (Exception x) {
            log.error("[data] Export record of {} {} can't be removed: {}", c.getCollectionName(), m, x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-file-reload-failed");
        }
        Set<YearMonth> s = exported.get(c);
        if ( s != null ) s.remove(m);
        reloadCounter.increment();
        log.info("[data] Aggregated {} of {} loaded back from the files: {} values in {} ms", c.getCollectionName(), m, lines, Now.NowUtcMs() - t0);
        return lines;
    }

    // ==========================
    // Purge

    /**
     * Remove the files older than the retention, at most once a day
     * @param nowMs - current time
     * @param force - run even when done less than a day ago
     * @return number of files removed, -1 when not run
     */
    public long purge(long nowMs, boolean force) {
        if ( !dataFileStore.isAvailable() || ( !force && nowMs - lastPurgeMs < DataAggregationClock.DAY_MS ) ) return -1;
        lastPurgeMs = nowMs;
        archiveLock.lock();
        try {
            return doPurge(nowMs);
        } finally {
            archiveLock.unlock();
        }
    }

    protected long doPurge(long nowMs) {
        YearMonth now = DataFileStore.monthOf(nowMs);
        YearMonth hourLimit = now.minusYears(Math.max(1, dataConfig.getDataAggrFileRetentionHourYears()));
        YearMonth dayLimit = now.minusYears(Math.max(1, dataConfig.getDataAggrFileRetentionDayYears()));
        long n = dataFileStore.purge(DataAggregationPeriod.HOUR, hourLimit) + dataFileStore.purge(DataAggregationPeriod.DAY, dayLimit);
        try {
            // Export records of the months removed for both period types
            YearMonth limit = hourLimit.isBefore(dayLimit) ? hourLimit : dayLimit;
            mongoTemplate.remove(new Query(Criteria.where("monthStartMs").lt(DataFileStore.monthStartMs(limit))), EXPORTS_COLLECTION);
        } catch (Exception x) {
            log.warn("[data] Old export records not removed: {}", x.getClass().getSimpleName());
        }
        refreshExported();
        if ( n > 0 ) log.info("[data] Aggregated data files purge: {} files removed (hours before {}, days before {})", n, hourLimit, dayLimit);
        return n;
    }

    // ==========================
    // Device deletion

    /**
     * Result of the deletion of the aggregated data of a device
     * @param values - aggregated values removed from MongoDB (hourly and daily)
     * @param files - month files removed
     */
    public record DeviceDeletion(long values, long files) {}

    /**
     * Delete the aggregated data of a device: hourly and daily values of all the collections in MongoDB, then the files
     * of the archived months. Waits for the end of a running export / reload of this instance.
     * @param deviceId - device id (checked by the caller)
     * @return the number of values and files removed
     * @throws ITParseException - database or file failure (data-aggr-delete-failed, data-aggr-file-delete-failed)
     */
    public DeviceDeletion deleteDevice(String deviceId) throws ITParseException {
        archiveLock.lock();
        try {
            long values = 0;
            try ( ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor() ) {
                ArrayList<Future<Long>> futures = new ArrayList<>();
                for ( DataCollection c : DataCollection.values() ) {
                    if ( c == DataCollection.NONE ) continue;
                    for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
                        // Shard key / index prefix: routed to the shard of the device
                        futures.add(ex.submit(() -> mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p))
                                .deleteMany(Filters.eq(DataRawValue.F_META_DEVICE_ID, deviceId)).getDeletedCount()));
                    }
                }
                for ( Future<Long> f : futures ) values += f.get();
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
                log.error("[data] Aggregated values deletion of device {} interrupted", deviceId);
                throw new ITParseException("data-aggr-delete-failed");
            } catch (ExecutionException x) {
                log.error("[data] Aggregated values of device {} can't be removed: {}", deviceId, ( x.getCause() != null ) ? x.getCause().getClass().getSimpleName() : "unknown");
                throw new ITParseException("data-aggr-delete-failed");
            }
            long files = dataFileStore.deleteDevice(deviceId);
            return new DeviceDeletion(values, files);
        } finally {
            archiveLock.unlock();
        }
    }

    protected static String exportId(DataCollection c, YearMonth m) {
        return DataFileStore.method(c) + "." + m;
    }
}
