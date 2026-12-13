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

import com.disk91.audit.integration.AuditIntegration;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.common.pdb.entities.Param;
import com.disk91.common.pdb.repositories.ParamRepository;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.config.ActionCatalog;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataAggregationJob;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.BulkOperations;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Aggregation framework: schedules the aggregators (one per collection, DataAggregator beans) on hourly and daily
 * periods. A job type is a (period, collection) pair, its position (start of the last aggregated period) is stored in
 * the parameters table (data.aggr.position.<period>.<collection>). The scheduler launches the periods ready one by one
 * (or in parallel when the aggregator allows it), a finished job launches the next one until the expected position
 * is reached (catch up). Setting an older position in the parameters table (or with the replay API) replays the
 * periods: the results of a period are always removed from the target before it is aggregated. With several instances,
 * a job type runs on the instance holding its lock (data_aggr_locks, lease renewed by the scheduler). Each job is
 * traced in the history (data_aggr_jobs), the metrics (Prometheus) and the audit log.
 */
@Service
public class DataAggregationService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String LOCKS_COLLECTION = "data_aggr_locks";
    public static final String PARAM_PREFIX = "data.aggr.position.";

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected ParamRepository paramRepository;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected MeterRegistry meterRegistry;

    @Autowired
    protected AuditIntegration auditIntegration;

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected DataAggregationArchiveService dataAggregationArchiveService;

    @Autowired(required = false)
    protected List<DataAggregator> aggregatorBeans;

    @Autowired(required = false)
    protected List<DataAggregationTarget> targets;

    /**
     * State of one job type on this instance
     */
    protected static class TypeState {
        protected final DataAggregationPeriod period;
        protected final DataCollection collection;
        protected final String key;
        // Start of the last aggregated period, -1 when not yet read
        protected long position = -1;
        // Next period to launch
        protected long nextLaunch = -1;
        // Incremented when the position changes outside of the progression (replay, lock taken): the jobs of an
        // older generation do not move the position
        protected long generation = 0;
        // Periods done after the position (parallel jobs finished before a previous one)
        protected final TreeSet<Long> done = new TreeSet<>();
        protected final TreeSet<Long> running = new TreeSet<>();
        protected boolean lockOwned = false;
        // Recalculation jobs may be waiting (refreshed by the scheduler, set by a request)
        protected volatile boolean hasPending = false;
        protected int consecutiveFailures = 0;
        protected long retryAfterMs = 0;
        protected volatile double lagS = Double.NaN;
        protected Timer successTimer;
        protected Timer failureTimer;
        protected Counter items;

        protected TypeState(DataAggregationPeriod period, DataCollection collection) {
            this.period = period;
            this.collection = collection;
            this.key = period.getValue() + "." + collection.getCollectionName();
        }
    }

    // Job types, the hourly ones first (the daily ones depend on them)
    protected final LinkedHashMap<String, TypeState> states = new LinkedHashMap<>();
    protected final ConcurrentHashMap<DataCollection, DataAggregator> aggregators = new ConcurrentHashMap<>();
    protected DataAggregationTarget target;
    protected ExecutorService pool;
    protected volatile boolean stopping = false;
    protected final AtomicInteger runningJobs = new AtomicInteger(0);
    // Lock owner id: instance id + random, unique for each run of the instance
    protected String runnerId;
    // Archive in files: one operation at a time (export, reload, purge), the jobs of a collection wait during its
    // export or reload; month to reload before a job can run on it
    protected ExecutorService fileExecutor;
    protected final Set<DataCollection> archiving = ConcurrentHashMap.newKeySet();
    protected final ConcurrentHashMap<DataCollection, java.time.YearMonth> reloadRequested = new ConcurrentHashMap<>();

    @PostConstruct
    protected void initAggregation() {
        byte[] r = new byte[4];
        new SecureRandom().nextBytes(r);
        runnerId = commonConfig.getInstanceId() + ":" + HexFormat.of().formatHex(r);

        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            for ( DataCollection c : DataCollection.values() ) {
                TypeState st = new TypeState(p, c);
                states.put(st.key, st);
                registerMetrics(st);
            }
        }
        Gauge.builder("data_aggr_running_total", runningJobs::get)
                .description("[data] Aggregation jobs running on this instance")
                .register(meterRegistry);

        if ( aggregatorBeans != null ) for ( DataAggregator a : aggregatorBeans ) registerAggregator(a);

        DataAggregationTargetType type = DataAggregationTargetType.fromValue(dataConfig.getDataAggrTarget());
        if ( targets != null ) for ( DataAggregationTarget t : targets ) if ( t.getType() == type ) target = t;
        if ( target == null ) {
            log.error("[data] Aggregation target {} not available, aggregations disabled", dataConfig.getDataAggrTarget());
        } else {
            target.init();
        }
        initHistoryIndexes();
        pool = Executors.newFixedThreadPool(Math.max(1, dataConfig.getDataAggrParallelMax()), new ThreadFactory() {
            private final AtomicInteger n = new AtomicInteger(0);
            @Override
            public Thread newThread(Runnable task) {
                Thread t = new Thread(task, "data-aggr-" + n.incrementAndGet());
                t.setDaemon(true);
                return t;
            }
        });
        fileExecutor = Executors.newSingleThreadExecutor(task -> {
            Thread t = new Thread(task, "data-aggr-file");
            t.setDaemon(true);
            return t;
        });
        log.info("[data] Aggregation framework initialized, {} parallel jobs, target {}, ready {} min after the end of a local hour",
                Math.max(1, dataConfig.getDataAggrParallelMax()), dataConfig.getDataAggrTarget(), readyDelayMs() / 60_000);
    }

    @PreDestroy
    protected void stopAggregation() {
        stopping = true;
        if ( fileExecutor != null ) fileExecutor.shutdownNow();
        if ( pool != null ) {
            pool.shutdown();
            try {
                if ( !pool.awaitTermination(20, TimeUnit.SECONDS) ) pool.shutdownNow();
            } catch (InterruptedException x) {
                pool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        // The other instances can take the job types without waiting for the lease end
        try {
            mongoTemplate.remove(new Query(Criteria.where("owner").is(runnerId)), LOCKS_COLLECTION);
        } catch (Exception x) {
            log.warn("[data] Aggregation locks not released: {}", x.getClass().getSimpleName());
        }
    }

    /**
     * Metrics of a job type: duration of the successful / failed jobs (count, sum, max), aggregated values, delay
     * behind the expected position, running jobs and consecutive failures
     * @param st - job type
     */
    protected void registerMetrics(TypeState st) {
        String p = st.period.getValue();
        String c = st.collection.getCollectionName();
        st.successTimer = Timer.builder("data_aggr_job_duration").description("[data] Duration of the aggregation jobs")
                .tag("period", p).tag("collection", c).tag("status", "success").register(meterRegistry);
        st.failureTimer = Timer.builder("data_aggr_job_duration").description("[data] Duration of the aggregation jobs")
                .tag("period", p).tag("collection", c).tag("status", "failed").register(meterRegistry);
        st.items = Counter.builder("data_aggr_items").description("[data] Aggregated values stored")
                .tag("period", p).tag("collection", c).register(meterRegistry);
        Gauge.builder("data_aggr_lag_seconds", () -> st.lagS).description("[data] Delay of the aggregation behind the expected position, NaN without aggregator")
                .tag("period", p).tag("collection", c).register(meterRegistry);
        Gauge.builder("data_aggr_running", () -> st.running.size()).description("[data] Aggregation jobs running on this instance")
                .tag("period", p).tag("collection", c).register(meterRegistry);
        Gauge.builder("data_aggr_consecutive_failures", () -> st.consecutiveFailures).description("[data] Consecutive failed aggregation jobs")
                .tag("period", p).tag("collection", c).register(meterRegistry);
    }

    /**
     * Indexes of the job history: per job type and period, by start time, and the TTL
     */
    protected void initHistoryIndexes() {
        try {
            mongoTemplate.indexOps(DataAggregationJob.COLLECTION).createIndex(new Index().on("period", Sort.Direction.ASC)
                    .on("collection", Sort.Direction.ASC).on("periodStartMs", Sort.Direction.ASC).named("data_aggr_job_type_period"));
            mongoTemplate.indexOps(DataAggregationJob.COLLECTION).createIndex(new Index().on("startedMs", Sort.Direction.DESC).named("data_aggr_job_started"));
            mongoTemplate.indexOps(DataAggregationJob.COLLECTION).createIndex(new Index().on("expireAt", Sort.Direction.ASC).expire(0).named("data_aggr_job_ttl"));
        } catch (Exception x) {
            log.error("[data] Error while creating the aggregation history indexes: {}", x.getMessage());
        }
    }

    // ================================================================================================================
    // Aggregators
    // ================================================================================================================

    /**
     * Register the aggregator of a collection, it replaces the previous one
     * @param a - aggregator
     */
    public void registerAggregator(DataAggregator a) {
        if ( a == null || a.getCollection() == null ) return;
        DataAggregator prev = aggregators.put(a.getCollection(), a);
        log.info("[data] Aggregator {} registered for {}{}", a.getClass().getSimpleName(), a.getCollection().getCollectionName(),
                ( prev != null ) ? " (replaces " + prev.getClass().getSimpleName() + ")" : "");
    }

    /**
     * Remove the aggregator of a collection, the running jobs end normally
     * @param collection - collection
     */
    public void unregisterAggregator(DataCollection collection) {
        if ( aggregators.remove(collection) != null ) log.info("[data] Aggregator of {} removed", collection.getCollectionName());
    }

    public DataAggregator getAggregator(DataCollection collection) {
        return aggregators.get(collection);
    }

    public boolean isEnabled() {
        return dataConfig.isDataAggrEnabled() && target != null;
    }

    public DataAggregationTarget getTarget() {
        return target;
    }

    public String getRunnerId() {
        return runnerId;
    }

    // ================================================================================================================
    // Positions
    // ================================================================================================================

    /**
     * Delay after the end of a local period before it can be aggregated
     * @return the delay in ms
     */
    public long readyDelayMs() {
        return DataAggregationClock.readyDelayMs(dataConfig.getDataAggrTimezoneMaxBehindHours(), dataConfig.getDataAggrReadyMarginMinutes(),
                dataConfig.getDataAggrReadyMinAgeHours());
    }

    /**
     * Key of the position of a job type in the parameters table
     * @param period - period
     * @param collection - collection
     * @return data.aggr.position.<period>.<collection>
     */
    public static String paramKey(DataAggregationPeriod period, DataCollection collection) {
        return PARAM_PREFIX + period.getValue() + "." + collection.getCollectionName();
    }

    /**
     * Read the position of a job type in the parameters table
     * @param period - period
     * @param collection - collection
     * @return the start of the last aggregated period, -1 when none
     */
    public long readPosition(DataAggregationPeriod period, DataCollection collection) {
        Param p = paramRepository.findByParamKey(paramKey(period, collection));
        return ( p != null ) ? p.getLongValue() : -1;
    }

    /**
     * Readable form of a position, stored as string value of the parameter
     * @param ms - position
     * @return ISO date
     */
    protected static String label(long ms) {
        return Instant.ofEpochMilli(ms).toString();
    }

    /**
     * Write a position, without condition (first position, replay)
     * @param period - period
     * @param collection - collection
     * @param position - start of the last aggregated period
     */
    protected void writePosition(DataAggregationPeriod period, DataCollection collection, long position) {
        Param p = paramRepository.findByParamKey(paramKey(period, collection));
        if ( p == null ) {
            p = new Param();
            p.setParamKey(paramKey(period, collection));
        }
        p.setLongValue(position);
        p.setStringValue(label(position));
        paramRepository.save(p);
    }

    /**
     * Create the position of a job type without position: hourly, the last hour ready (or data.aggr.initial.days.back
     * days before); daily, the first day fully covered by the hourly aggregation
     * @param st - job type
     * @param nowMs - current time
     * @return the position
     */
    protected long initPosition(TypeState st, long nowMs) {
        long pos;
        if ( st.period == DataAggregationPeriod.HOUR ) {
            pos = DataAggregationClock.initialHourPosition(nowMs, readyDelayMs(), dataConfig.getDataAggrInitialDaysBack());
        } else {
            long hour = readPosition(DataAggregationPeriod.HOUR, st.collection);
            if ( hour < 0 ) hour = DataAggregationClock.initialHourPosition(nowMs, readyDelayMs(), dataConfig.getDataAggrInitialDaysBack());
            pos = DataAggregationClock.initialDayPosition(hour + DataAggregationClock.HOUR_MS);
        }
        writePosition(st.period, st.collection, pos);
        log.info("[data] Aggregation {} of {} starts after {}", st.period.getValue(), st.collection.getCollectionName(), label(pos));
        return pos;
    }

    /**
     * Align the state of a job type on the stored position. A position changed outside of the progression (manual
     * update of the parameters table, replay API, other instance) restarts the progression from it: the jobs running
     * on the previous positions no longer move the position.
     * @param st - job type
     * @param stored - stored position
     * @param source - who changed the position, for the audit
     */
    protected void syncPosition(TypeState st, long stored, String source) {
        if ( st.position == stored ) return;
        if ( st.position >= 0 ) {
            if ( stored < st.position ) {
                log.warn("[data] Aggregation {} of {} replayed from {}", st.period.getValue(), st.collection.getCollectionName(), label(stored + st.period.getDurationMs()));
                auditIntegration.auditLog(
                        ModuleCatalog.Modules.DATA,
                        ActionCatalog.getActionName(ActionCatalog.Actions.AGGREGATION_REPLAY),
                        source,
                        "Aggregation {1} of {2} replayed from {3}",
                        new String[]{ st.period.getValue(), st.collection.getCollectionName(), label(stored + st.period.getDurationMs()) }
                );
            } else {
                log.info("[data] Aggregation {} of {} position moved to {}", st.period.getValue(), st.collection.getCollectionName(), label(stored));
            }
        }
        st.generation++;
        st.done.clear();
        st.position = stored;
        st.nextLaunch = stored + st.period.getDurationMs();
    }

    /**
     * Replay a job type from a period: its position is moved before it, the periods are aggregated again (their
     * previous results are removed). Replaying hours also replays the days containing them.
     * @param period - period
     * @param collection - collection
     * @param fromMs - first period to aggregate again, aligned on the period
     * @param requester - who requests the replay, for the audit
     */
    public synchronized void replay(DataAggregationPeriod period, DataCollection collection, long fromMs, String requester) {
        long pos = DataAggregationClock.floor(fromMs, period) - period.getDurationMs();
        writePosition(period, collection, pos);
        TypeState st = states.get(period.getValue() + "." + collection.getCollectionName());
        if ( st.position >= 0 ) {
            syncPosition(st, pos, requester);
        } else {
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.DATA,
                    ActionCatalog.getActionName(ActionCatalog.Actions.AGGREGATION_REPLAY),
                    requester,
                    "Aggregation {1} of {2} replayed from {3}",
                    new String[]{ period.getValue(), collection.getCollectionName(), label(pos + period.getDurationMs()) }
            );
        }
        st.retryAfterMs = 0;
    }

    // ================================================================================================================
    // Scheduling
    // ================================================================================================================

    /**
     * Scheduler: launch the periods ready. Not run during the functional tests (they call tick directly).
     */
    @Scheduled(fixedDelayString = "${data.aggr.check.ms:60000}", initialDelay = 60_000)
    protected void scheduledTick() {
        if ( commonTestsService.isFunctionalTestsRunning() ) return;
        try {
            tick(Now.NowUtcMs());
        } catch (Exception x) {
            log.error("[data] Aggregation scheduler failed: {}", x.getClass().getSimpleName());
        }
    }

    /**
     * One scheduler pass: take / renew the locks of the job types having an aggregator, read their positions, launch
     * the periods ready and update the delay metrics
     * @param nowMs - current time
     */
    public synchronized void tick(long nowMs) {
        long expectedHour = DataAggregationClock.expectedPosition(DataAggregationPeriod.HOUR, nowMs, readyDelayMs());
        long expectedDay = DataAggregationClock.lastReadyDay(expectedHour);
        for ( TypeState st : states.values() ) {
            long stored = readPosition(st.period, st.collection);
            boolean active = isEnabled() && !stopping && aggregators.containsKey(st.collection);
            if ( active && acquireLock(st, nowMs) ) {
                if ( stored < 0 ) stored = initPosition(st, nowMs);
                syncPosition(st, stored, "param");
                st.hasPending = hasPendingJobs(st);
                launch(st, nowMs);
            }
            // Delay behind the expected position, computed by all the instances
            long expected = ( st.period == DataAggregationPeriod.HOUR ) ? expectedHour : expectedDay;
            st.lagS = ( aggregators.containsKey(st.collection) && stored >= 0 ) ? DataAggregationClock.lagMs(stored, expected) / 1000.0 : Double.NaN;
        }
        // The functional tests run the archive operations themselves
        if ( isEnabled() && !stopping && !commonTestsService.isFunctionalTestsRunning() ) archiveStep(nowMs);
    }

    /**
     * Archive in files, for the collections whose two job types are handled by this instance and have no job running:
     * reload a month needed by a job, otherwise export the oldest complete month; purge the old files once a day
     * @param nowMs - current time
     */
    protected void archiveStep(long nowMs) {
        dataAggregationArchiveService.refreshExported();
        for ( DataCollection c : aggregators.keySet() ) {
            TypeState h = states.get(DataAggregationPeriod.HOUR.getValue() + "." + c.getCollectionName());
            TypeState d = states.get(DataAggregationPeriod.DAY.getValue() + "." + c.getCollectionName());
            if ( h == null || d == null || !h.lockOwned || !d.lockOwned || h.position < 0 || d.position < 0 ) continue;
            if ( !h.running.isEmpty() || !d.running.isEmpty() || archiving.contains(c) ) continue;
            java.time.YearMonth reload = reloadRequested.remove(c);
            if ( reload != null ) {
                runArchive(c, "reload", () -> dataAggregationArchiveService.reloadMonth(c, reload));
                continue;
            }
            if ( h.hasPending || d.hasPending ) continue;
            try {
                java.time.YearMonth m = dataAggregationArchiveService.nextExportable(c, h.position, d.position);
                if ( m != null ) runArchive(c, "export", () -> dataAggregationArchiveService.exportMonth(c, m));
            } catch (Exception x) {
                log.error("[data] Export of {} not checked: {}", c.getCollectionName(), x.getClass().getSimpleName());
            }
        }
        try {
            fileExecutor.submit(() -> dataAggregationArchiveService.purge(Now.NowUtcMs(), false));
        } catch (RejectedExecutionException ignored) {
            // Stopping
        }
    }

    @FunctionalInterface
    protected interface ArchiveOperation {
        long run() throws ITParseException;
    }

    /**
     * Run an archive operation of a collection on the file thread, its jobs wait meanwhile
     * @param c - collection
     * @param name - operation name for the logs
     * @param op - operation
     */
    protected void runArchive(DataCollection c, String name, ArchiveOperation op) {
        archiving.add(c);
        try {
            fileExecutor.submit(() -> {
                try {
                    op.run();
                } catch (ITParseException x) {
                    log.error("[data] Archive {} of {} failed: {}", name, c.getCollectionName(), x.getMessage());
                } catch (Exception x) {
                    log.error("[data] Archive {} of {} failed: {}", name, c.getCollectionName(), x.getClass().getSimpleName());
                } finally {
                    archiving.remove(c);
                }
            });
        } catch (RejectedExecutionException x) {
            archiving.remove(c);
        }
    }

    /**
     * A job needs a period of an exported month: ask its reload (the oldest month first)
     * @param c - collection
     * @param periodStartMs - period start
     */
    protected void requestReload(DataCollection c, long periodStartMs) {
        java.time.YearMonth m = DataFileStore.monthOf(periodStartMs);
        reloadRequested.merge(c, m, (a, b) -> a.isBefore(b) ? a : b);
    }

    /**
     * Launch the periods ready of a job type, within the limits: global parallelism, parallelism of the collection
     * (1 when the aggregator is not parallelizable), retry delay after a failure
     * @param st - job type, lock owned
     * @param nowMs - current time
     */
    protected void launch(TypeState st, long nowMs) {
        DataAggregator a = aggregators.get(st.collection);
        if ( a == null || !st.lockOwned || stopping || st.position < 0 || nowMs < st.retryAfterMs ) return;
        // Export or reload in files of the collection running: its jobs wait
        if ( archiving.contains(st.collection) ) return;
        int typeMax = a.isParallelizable() ? Math.max(1, dataConfig.getDataAggrParallelPerCollection()) : 1;
        int globalMax = Math.max(1, dataConfig.getDataAggrParallelMax());
        long p = st.period.getDurationMs();
        while ( runningJobs.get() < globalMax && st.running.size() < typeMax ) {
            long start = st.nextLaunch;
            if ( st.done.contains(start) ) {
                st.nextLaunch += p;
                continue;
            }
            // A job of a previous generation still runs on this period: wait for its end
            if ( st.running.contains(start) ) break;
            if ( !isReady(st, start, nowMs) ) break;
            if ( dataAggregationArchiveService.isExported(st.collection, start) ) {
                // Month in files (replay): loaded back in MongoDB first
                requestReload(st.collection, start);
                break;
            }
            st.running.add(start);
            runningJobs.incrementAndGet();
            st.nextLaunch += p;
            final long gen = st.generation;
            try {
                pool.submit(() -> runJob(st, a, start, gen));
            } catch (RejectedExecutionException x) {
                st.running.remove(start);
                runningJobs.decrementAndGet();
                st.nextLaunch = start;
                break;
            }
        }
        // Recalculations use the remaining slots: the progression (on time aggregation) comes first
        if ( st.hasPending ) launchPending(st, a, nowMs, typeMax, globalMax);
    }

    /**
     * Launch the recalculation jobs waiting for a job type, oldest period first. A period after the position is left to
     * the progression (replay done meanwhile); a day waits for the recalculation of its hours.
     * @param st - job type, lock owned
     * @param a - aggregator
     * @param nowMs - current time
     * @param typeMax - maximum jobs of the job type
     * @param globalMax - maximum jobs of the instance
     */
    protected void launchPending(TypeState st, DataAggregator a, long nowMs, int typeMax, int globalMax) {
        if ( runningJobs.get() >= globalMax || st.running.size() >= typeMax ) return;
        List<DataAggregationJob> pending;
        try {
            pending = mongoTemplate.find(new Query(Criteria.where("period").is(st.period).and("collection").is(st.collection)
                    .and("status").is(DataAggregationJobStatus.PENDING)).with(Sort.by(Sort.Direction.ASC, "periodStartMs"))
                    .limit(typeMax + 24), DataAggregationJob.class);
        } catch (Exception x) {
            log.error("[data] Aggregation recalculations of {} can't be read: {}", st.key, x.getClass().getSimpleName());
            return;
        }
        if ( pending.isEmpty() ) {
            st.hasPending = false;
            return;
        }
        for ( DataAggregationJob job : pending ) {
            if ( runningJobs.get() >= globalMax || st.running.size() >= typeMax ) return;
            long start = job.getPeriodStartMs();
            if ( start > st.position ) {
                // Not aggregated anymore (position moved back): the progression aggregates it
                closePending(job, "data-aggr-recalc-replayed", nowMs);
                continue;
            }
            if ( st.running.contains(start) ) continue;
            if ( st.period == DataAggregationPeriod.DAY && hoursPending(st.collection, start) ) continue;
            if ( dataAggregationArchiveService.isExported(st.collection, start) ) {
                // Month in files: loaded back in MongoDB first
                requestReload(st.collection, start);
                continue;
            }
            DataAggregationJob claimed = claimPending(job, nowMs);
            if ( claimed == null ) continue;
            st.running.add(start);
            runningJobs.incrementAndGet();
            try {
                pool.submit(() -> runRecalcJob(st, a, claimed));
            } catch (RejectedExecutionException x) {
                st.running.remove(start);
                runningJobs.decrementAndGet();
                requeue(claimed);
                return;
            }
        }
    }

    /**
     * Launch the periods ready of all the job types owned (a job has ended, slots are free)
     * @param nowMs - current time
     */
    protected void launchAll(long nowMs) {
        for ( TypeState st : states.values() ) launch(st, nowMs);
    }

    /**
     * True when a period can be aggregated
     * @param st - job type
     * @param start - period start
     * @param nowMs - current time
     * @return true when the period is complete (hour) or all its hours are aggregated (day)
     */
    protected boolean isReady(TypeState st, long start, long nowMs) {
        if ( st.period == DataAggregationPeriod.HOUR ) return DataAggregationClock.isHourReady(start, nowMs, readyDelayMs());
        TypeState hour = states.get(DataAggregationPeriod.HOUR.getValue() + "." + st.collection.getCollectionName());
        long hourPos = ( hour.lockOwned && hour.position >= 0 ) ? hour.position : readPosition(DataAggregationPeriod.HOUR, st.collection);
        return DataAggregationClock.isDayReady(start, hourPos);
    }

    // ================================================================================================================
    // Jobs
    // ================================================================================================================

    /**
     * Run one aggregation job: history entry, removal of the previous results of the period, aggregation, then
     * traceability (history, metrics, audit) and progression
     * @param st - job type
     * @param a - aggregator
     * @param start - period start
     * @param generation - generation of the state when launched
     */
    protected void runJob(TypeState st, DataAggregator a, long start, long generation) {
        long t0 = Now.NowUtcMs();
        DataAggregationJob job = new DataAggregationJob();
        job.setPeriod(st.period);
        job.setCollection(st.collection);
        job.setPeriodStartMs(start);
        job.setPeriodEndMs(start + st.period.getDurationMs());
        job.setStatus(DataAggregationJobStatus.RUNNING);
        job.setInstanceId(commonConfig.getInstanceId());
        job.setRunnerId(runnerId);
        job.setStartedMs(t0);
        job.setExpireAt(new Date(t0 + Math.max(1, dataConfig.getDataAggrHistoryDays()) * DataAggregationClock.DAY_MS));
        DataAggregationJobStatus s = execute(st, a, job, true);
        onJobEnd(st, start, generation, s == DataAggregationJobStatus.SUCCESS, s == DataAggregationJobStatus.ABORTED, Now.NowUtcMs());
    }

    /**
     * Run one recalculation job (claimed): same processing, the position is not changed
     * @param st - job type
     * @param a - aggregator
     * @param job - history entry, running
     */
    protected void runRecalcJob(TypeState st, DataAggregator a, DataAggregationJob job) {
        DataAggregationJobStatus s = execute(st, a, job, false);
        onRecalcEnd(st, job.getPeriodStartMs(), s, Now.NowUtcMs());
    }

    /**
     * Aggregate one period: removal of its previous results, aggregation, then history, metrics and audit. A
     * recalculation interrupted by the instance stop is put back in the waiting jobs.
     * @param st - job type
     * @param a - aggregator
     * @param job - history entry, running
     * @param insert - create the history entry (job of the progression)
     * @return SUCCESS, FAILED or ABORTED
     */
    protected DataAggregationJobStatus execute(TypeState st, DataAggregator a, DataAggregationJob job, boolean insert) {
        long start = job.getPeriodStartMs();
        long end = job.getPeriodEndMs();
        long t0 = job.getStartedMs();
        boolean success = false;
        String error = null;
        long items = 0;
        try {
            if ( insert ) {
                job.setReplay(isAlreadyAggregated(st, start));
                mongoTemplate.insert(job);
            }
            target.deletePeriod(st.collection, st.period, start, end);
            items = a.aggregate(new DataAggregationContext(job.getId(), st.period, st.collection, start, end, job.isReplay(), target, () -> stopping));
            success = true;
        } catch (ITParseException x) {
            error = x.getMessage();
        } catch (Exception x) {
            // The message may contain data, only the type is kept
            error = x.getClass().getSimpleName();
        }
        long t1 = Now.NowUtcMs();
        boolean aborted = !success && stopping;
        job.setStatus(success ? DataAggregationJobStatus.SUCCESS : ( aborted ? DataAggregationJobStatus.ABORTED : DataAggregationJobStatus.FAILED ));
        job.setEndedMs(t1);
        job.setDurationMs(t1 - t0);
        job.setItems(items);
        job.setError(error);
        if ( aborted && job.isRecalc() ) {
            // Done again by the instance handling the job type
            job.setStatus(DataAggregationJobStatus.PENDING);
            job.setEndedMs(0);
            job.setDurationMs(0);
        }
        try {
            mongoTemplate.save(job);
        } catch (Exception x) {
            log.error("[data] Aggregation history not updated: {}", x.getClass().getSimpleName());
        }
        traceJob(st, job, success, aborted);
        return success ? DataAggregationJobStatus.SUCCESS : ( aborted ? DataAggregationJobStatus.ABORTED : DataAggregationJobStatus.FAILED );
    }

    /**
     * True when the period has already been aggregated successfully (replay)
     * @param st - job type
     * @param start - period start
     * @return true when a successful job exists in the history
     */
    protected boolean isAlreadyAggregated(TypeState st, long start) {
        return mongoTemplate.exists(new Query(Criteria.where("period").is(st.period).and("collection").is(st.collection)
                .and("periodStartMs").is(start).and("status").is(DataAggregationJobStatus.SUCCESS)), DataAggregationJob.class);
    }

    /**
     * Logs, metrics and audit of a finished job
     * @param st - job type
     * @param job - history entry
     * @param success - true when aggregated
     * @param aborted - true when interrupted by the instance stop
     */
    protected void traceJob(TypeState st, DataAggregationJob job, boolean success, boolean aborted) {
        String[] params = new String[]{
                st.period.getValue(), st.collection.getCollectionName(), label(job.getPeriodStartMs()), "" + job.getDurationMs(),
                "" + job.getItems(), ( job.getError() != null ) ? job.getError() : ""
        };
        if ( success ) {
            st.successTimer.record(job.getDurationMs(), TimeUnit.MILLISECONDS);
            st.items.increment(job.getItems());
            log.debug("[data] Aggregation {} of {} for {} done in {} ms, {} values", (Object[]) params);
            if ( dataConfig.isDataAggrAuditSuccess() ) {
                auditIntegration.auditLog(
                        ModuleCatalog.Modules.DATA,
                        ActionCatalog.getActionName(ActionCatalog.Actions.AGGREGATION_SUCCESS),
                        "system",
                        "Aggregation {1} of {2} for {3} done in {4} ms, {5} values" + ( job.isRecalc() ? " (recalculation)" : ( job.isReplay() ? " (replay)" : "" ) ),
                        params
                );
            }
        } else if ( aborted ) {
            log.warn("[data] Aggregation {} of {} for {} aborted (instance stopping)", st.period.getValue(), st.collection.getCollectionName(), label(job.getPeriodStartMs()));
        } else {
            st.failureTimer.record(job.getDurationMs(), TimeUnit.MILLISECONDS);
            log.error("[data] Aggregation {} of {} for {} failed: {}", st.period.getValue(), st.collection.getCollectionName(), label(job.getPeriodStartMs()), job.getError());
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.DATA,
                    ActionCatalog.getActionName(ActionCatalog.Actions.AGGREGATION_FAILURE),
                    "system",
                    "Aggregation {1} of {2} for {3} failed after {4} ms: {6}",
                    params
            );
        }
    }

    /**
     * End of a job: move the position over the contiguous periods done, delay the job type after a failure, launch
     * the next periods
     * @param st - job type
     * @param start - period start
     * @param generation - generation of the state when launched
     * @param success - true when aggregated
     * @param aborted - true when interrupted by the instance stop
     * @param nowMs - current time
     */
    protected synchronized void onJobEnd(TypeState st, long start, long generation, boolean success, boolean aborted, long nowMs) {
        st.running.remove(start);
        runningJobs.decrementAndGet();
        if ( aborted ) return;
        if ( success ) {
            st.consecutiveFailures = 0;
            if ( generation == st.generation ) {
                st.done.add(start);
                advance(st);
            }
        } else {
            st.consecutiveFailures++;
            st.retryAfterMs = nowMs + Math.max(1, dataConfig.getDataAggrRetryMinutes()) * 60_000L;
            // The failed period is the next one launched after the retry delay
            if ( generation == st.generation && start < st.nextLaunch ) st.nextLaunch = start;
        }
        launchAll(nowMs);
    }

    /**
     * End of a recalculation job: the position is not changed, a failed recalculation is not retried (it can be
     * requested again), the next jobs are launched
     * @param st - job type
     * @param start - period start
     * @param status - result
     * @param nowMs - current time
     */
    protected synchronized void onRecalcEnd(TypeState st, long start, DataAggregationJobStatus status, long nowMs) {
        st.running.remove(start);
        runningJobs.decrementAndGet();
        if ( status == DataAggregationJobStatus.ABORTED ) return;
        if ( status == DataAggregationJobStatus.SUCCESS ) st.consecutiveFailures = 0;
        else st.consecutiveFailures++;
        launchAll(nowMs);
    }

    /**
     * Move the position over the contiguous periods done. The stored position is updated only when it has not been
     * changed outside (compare and set): otherwise the state restarts from the stored position.
     * @param st - job type
     */
    protected void advance(TypeState st) {
        long p = st.period.getDurationMs();
        while ( st.done.contains(st.position + p) ) {
            long next = st.position + p;
            if ( paramRepository.updateLongValueIf(paramKey(st.period, st.collection), st.position, next, label(next)) != 1 ) {
                syncPosition(st, readPosition(st.period, st.collection), "param");
                return;
            }
            st.done.remove(next);
            st.position = next;
            if ( st.period == DataAggregationPeriod.HOUR ) replayDayOf(st.collection, next);
        }
        st.done.headSet(st.position, true).clear();
    }

    /**
     * An hour aggregated again (replay) belongs to a day already aggregated: the daily position is moved before this
     * day, the day is aggregated again when all its hours are done
     * @param collection - collection
     * @param hourStart - hour aggregated
     */
    protected void replayDayOf(DataCollection collection, long hourStart) {
        long day = DataAggregationClock.floor(hourStart, DataAggregationPeriod.DAY);
        long dayPos = readPosition(DataAggregationPeriod.DAY, collection);
        if ( dayPos < 0 || day > dayPos ) return;
        long newPos = day - DataAggregationClock.DAY_MS;
        if ( paramRepository.updateLongValueIf(paramKey(DataAggregationPeriod.DAY, collection), dayPos, newPos, label(newPos)) == 1 ) {
            log.info("[data] Aggregation day of {} replayed from {} (hours aggregated again)", collection.getCollectionName(), label(day));
            TypeState ds = states.get(DataAggregationPeriod.DAY.getValue() + "." + collection.getCollectionName());
            if ( ds.position >= 0 ) syncPosition(ds, newPos, "replay");
        }
    }

    // ================================================================================================================
    // Recalculations
    // ================================================================================================================

    /**
     * Queue the recalculation of the periods [fromMs, endMs[ of a job type: one waiting job per period, a period
     * already waiting is not queued twice. The jobs are run by the instance handling the job type, the position is not
     * changed.
     * @param period - period
     * @param collection - collection
     * @param fromMs - first period start, aligned
     * @param endMs - end of the last period, aligned
     * @param requester - login of the requester
     * @return { periods queued, periods already waiting }
     */
    public int[] queueRecalculation(DataAggregationPeriod period, DataCollection collection, long fromMs, long endMs, String requester) {
        long p = period.getDurationMs();
        long now = Now.NowUtcMs();
        Date expire = new Date(now + Math.max(1, dataConfig.getDataAggrHistoryDays()) * DataAggregationClock.DAY_MS);
        BulkOperations bulk = mongoTemplate.bulkOps(BulkOperations.BulkMode.UNORDERED, DataAggregationJob.class);
        int n = 0;
        for ( long s = fromMs ; s < endMs ; s += p ) {
            Query q = new Query(Criteria.where("period").is(period).and("collection").is(collection)
                    .and("periodStartMs").is(s).and("status").is(DataAggregationJobStatus.PENDING));
            Update u = new Update().setOnInsert("periodEndMs", s + p).setOnInsert("replay", true).setOnInsert("recalc", true)
                    .setOnInsert("requestedBy", requester).setOnInsert("startedMs", now).setOnInsert("endedMs", 0L)
                    .setOnInsert("durationMs", 0L).setOnInsert("items", 0L).setOnInsert("expireAt", expire);
            bulk.upsert(q, u);
            n++;
        }
        if ( n == 0 ) return new int[]{ 0, 0 };
        int queued = bulk.execute().getUpserts().size();
        states.get(period.getValue() + "." + collection.getCollectionName()).hasPending = true;
        return new int[]{ queued, n - queued };
    }

    /**
     * True when recalculation jobs are waiting for a job type
     * @param st - job type
     * @return true when at least one job is waiting
     */
    protected boolean hasPendingJobs(TypeState st) {
        try {
            return mongoTemplate.exists(new Query(Criteria.where("period").is(st.period).and("collection").is(st.collection)
                    .and("status").is(DataAggregationJobStatus.PENDING)), DataAggregationJob.class);
        } catch (Exception x) {
            return false;
        }
    }

    /**
     * True when hours of a day are waiting or running for a recalculation: the day is recalculated after them
     * @param collection - collection
     * @param dayStart - day start
     * @return true when the day must wait
     */
    protected boolean hoursPending(DataCollection collection, long dayStart) {
        return mongoTemplate.exists(new Query(Criteria.where("period").is(DataAggregationPeriod.HOUR).and("collection").is(collection)
                .and("recalc").is(true).and("status").in(DataAggregationJobStatus.PENDING, DataAggregationJobStatus.RUNNING)
                .and("periodStartMs").gte(dayStart).lt(dayStart + DataAggregationClock.DAY_MS)), DataAggregationJob.class);
    }

    /**
     * Take a waiting job (one instance only)
     * @param job - waiting job
     * @param nowMs - current time
     * @return the job running, null when taken by another instance meanwhile
     */
    protected DataAggregationJob claimPending(DataAggregationJob job, long nowMs) {
        return mongoTemplate.findAndModify(
                new Query(Criteria.where("_id").is(job.getId()).and("status").is(DataAggregationJobStatus.PENDING)),
                new Update().set("status", DataAggregationJobStatus.RUNNING).set("instanceId", commonConfig.getInstanceId())
                        .set("runnerId", runnerId).set("startedMs", nowMs),
                FindAndModifyOptions.options().returnNew(true), DataAggregationJob.class);
    }

    /**
     * Put back a claimed job in the waiting jobs (not launched)
     * @param job - job
     */
    protected void requeue(DataAggregationJob job) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(job.getId())),
                new Update().set("status", DataAggregationJobStatus.PENDING), DataAggregationJob.class);
    }

    /**
     * Close a waiting job without running it
     * @param job - job
     * @param reason - error slug
     * @param nowMs - current time
     */
    protected void closePending(DataAggregationJob job, String reason, long nowMs) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(job.getId()).and("status").is(DataAggregationJobStatus.PENDING)),
                new Update().set("status", DataAggregationJobStatus.ABORTED).set("endedMs", nowMs).set("error", reason), DataAggregationJob.class);
        log.info("[data] Aggregation recalculation {} of {} for {} not needed: {}", job.getPeriod().getValue(), job.getCollection().getCollectionName(),
                label(job.getPeriodStartMs()), reason);
    }

    // ================================================================================================================
    // Locks
    // ================================================================================================================

    /**
     * Take or renew the lock of a job type: the instance holding it is the only one aggregating this job type. A lock
     * newly taken aborts the jobs left running by its previous owner (instance stopped) and restarts from the stored
     * position.
     * @param st - job type
     * @param nowMs - current time
     * @return true when the lock is held by this instance
     */
    protected boolean acquireLock(TypeState st, long nowMs) {
        Query q = new Query(new Criteria().andOperator(
                Criteria.where("_id").is(st.key),
                new Criteria().orOperator(Criteria.where("owner").is(runnerId), Criteria.where("untilMs").lt(nowMs))
        ));
        Update u = new Update().set("owner", runnerId).set("instanceId", commonConfig.getInstanceId())
                .set("untilMs", nowMs + Math.max(30, dataConfig.getDataAggrLockLeaseS()) * 1000L);
        try {
            Document prev = mongoTemplate.findAndModify(q, u, FindAndModifyOptions.options().upsert(true).returnNew(false), Document.class, LOCKS_COLLECTION);
            if ( prev == null || !runnerId.equals(prev.getString("owner")) || !st.lockOwned ) {
                abortStaleJobs(st, nowMs);
                st.generation++;
                st.done.clear();
                st.position = -1;
                log.info("[data] Aggregation {} of {} handled by this instance", st.period.getValue(), st.collection.getCollectionName());
            }
            st.lockOwned = true;
            return true;
        } catch (DuplicateKeyException x) {
            // Held by another instance
            if ( st.lockOwned ) log.warn("[data] Aggregation {} of {} taken by another instance", st.period.getValue(), st.collection.getCollectionName());
            st.lockOwned = false;
            return false;
        } catch (Exception x) {
            log.error("[data] Aggregation lock {} failed: {}", st.key, x.getClass().getSimpleName());
            st.lockOwned = false;
            return false;
        }
    }

    /**
     * Mark as aborted the jobs of a job type left running by another instance or a previous run
     * @param st - job type
     * @param nowMs - current time
     */
    protected void abortStaleJobs(TypeState st, long nowMs) {
        // Recalculations are waiting again, the other jobs are done again by the progression
        mongoTemplate.updateMulti(
                new Query(Criteria.where("period").is(st.period).and("collection").is(st.collection)
                        .and("status").is(DataAggregationJobStatus.RUNNING).and("runnerId").ne(runnerId).and("recalc").is(true)),
                new Update().set("status", DataAggregationJobStatus.PENDING).set("endedMs", 0L),
                DataAggregationJob.class);
        mongoTemplate.updateMulti(
                new Query(Criteria.where("period").is(st.period).and("collection").is(st.collection)
                        .and("status").is(DataAggregationJobStatus.RUNNING).and("runnerId").ne(runnerId)),
                new Update().set("status", DataAggregationJobStatus.ABORTED).set("endedMs", nowMs).set("error", "data-aggr-job-interrupted"),
                DataAggregationJob.class);
    }

    // ================================================================================================================
    // State for the APIs and the tests
    // ================================================================================================================

    /**
     * Number of jobs running on this instance
     * @return running jobs
     */
    public synchronized int getRunningCount() {
        return runningJobs.get();
    }

    /**
     * Wait for the end of the jobs running on this instance (functional tests)
     * @param timeoutMs - maximum wait
     * @return true when no job is running
     */
    public boolean waitIdle(long timeoutMs) {
        long end = Now.NowUtcMs() + timeoutMs;
        while ( Now.NowUtcMs() < end ) {
            if ( getRunningCount() == 0 ) return true;
            Now.sleep(20);
        }
        return getRunningCount() == 0;
    }

    /**
     * Consecutive failures of a job type on this instance
     * @param period - period
     * @param collection - collection
     * @return the number of consecutive failures
     */
    public synchronized int getConsecutiveFailures(DataAggregationPeriod period, DataCollection collection) {
        return states.get(period.getValue() + "." + collection.getCollectionName()).consecutiveFailures;
    }

    /**
     * Allow a job type to retry now after a failure (functional tests)
     * @param period - period
     * @param collection - collection
     */
    public synchronized void clearRetryDelay(DataAggregationPeriod period, DataCollection collection) {
        states.get(period.getValue() + "." + collection.getCollectionName()).retryAfterMs = 0;
    }

    /**
     * Forget the state of a job type (functional tests cleaning): the position is read again at the next tick
     * @param period - period
     * @param collection - collection
     */
    public synchronized void resetState(DataAggregationPeriod period, DataCollection collection) {
        TypeState st = states.get(period.getValue() + "." + collection.getCollectionName());
        st.generation++;
        st.done.clear();
        st.position = -1;
        st.nextLaunch = -1;
        st.consecutiveFailures = 0;
        st.retryAfterMs = 0;
        st.lockOwned = false;
        mongoTemplate.remove(new Query(Criteria.where("_id").is(st.key)), LOCKS_COLLECTION);
    }
}
