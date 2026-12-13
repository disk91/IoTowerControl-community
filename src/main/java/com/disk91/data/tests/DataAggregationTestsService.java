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

import com.disk91.audit.pdb.entities.Audit;
import com.disk91.audit.pdb.repositories.AuditRepository;
import com.disk91.common.pdb.entities.Param;
import com.disk91.common.pdb.repositories.ParamRepository;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.data.api.interfaces.DataAggregationJobResponseItf;
import com.disk91.data.api.interfaces.DataAggregationRecalculateBody;
import com.disk91.data.api.interfaces.DataAggregationRecalculateResponseItf;
import com.disk91.data.api.interfaces.DataAggregationReplayBody;
import com.disk91.data.api.interfaces.DataAggregationStatusResponseItf;
import com.disk91.data.api.interfaces.DataAggregationTypeStatusResponseItf;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataAggregationJob;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataAggregationMongoTarget;
import com.disk91.data.services.DataAggregationService;
import com.disk91.data.services.DataAggregationStatusService;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCache;
import com.disk91.users.services.UsersRolesCache;
import com.disk91.users.tests.UsersTestsService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Functional tests of the aggregation framework with test aggregators: catch up, parallelism, daily jobs, replay
 * (parameters table and API), failure and retry, status and history APIs, metrics
 */
@Service
public class DataAggregationTestsService {

    protected static final String TEST_DEVICE = "itc-test-aggr-device";
    protected static final long H = DataAggregationClock.HOUR_MS;
    protected static final long D = DataAggregationClock.DAY_MS;
    protected static final DataCollection[] TEST_COLLECTIONS = { DataCollection.CALCULATION, DataCollection.COUNTER };

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected DataAggregationService dataAggregationService;

    @Autowired
    protected DataAggregationStatusService dataAggregationStatusService;

    @Autowired
    protected ParamRepository paramRepository;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected MeterRegistry meterRegistry;

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected AuditRepository auditRepository;

    @Autowired
    protected UserCache userCache;

    // Roles of the test user before it is made god admin, restored by the cleaning
    protected ArrayList<String> savedRoles = null;

    // Concurrency of all the test aggregators
    protected final AtomicInteger globalCurrent = new AtomicInteger(0);
    protected final AtomicInteger globalMax = new AtomicInteger(0);

    /**
     * Test aggregator: stores one value per period, records the calls and the concurrency, can fail on a period
     */
    protected class TestAggregator implements DataAggregator {
        protected final DataCollection collection;
        protected final boolean parallel;
        protected volatile long sleepMs;
        protected volatile long failStart = -1;
        protected final ConcurrentLinkedQueue<String> calls = new ConcurrentLinkedQueue<>();
        protected final AtomicInteger current = new AtomicInteger(0);
        protected final AtomicInteger max = new AtomicInteger(0);

        protected TestAggregator(DataCollection collection, boolean parallel, long sleepMs) {
            this.collection = collection;
            this.parallel = parallel;
            this.sleepMs = sleepMs;
        }

        @Override
        public DataCollection getCollection() { return collection; }

        @Override
        public boolean isParallelizable() { return parallel; }

        @Override
        public long aggregate(DataAggregationContext ctx) throws ITParseException {
            // Concurrency of the hourly jobs of this collection (its daily job is another job type, it can run with them)
            boolean hour = ctx.getPeriod() == DataAggregationPeriod.HOUR;
            if ( hour ) max.accumulateAndGet(current.incrementAndGet(), Math::max);
            globalMax.accumulateAndGet(globalCurrent.incrementAndGet(), Math::max);
            try {
                Now.sleep(sleepMs);
                if ( ctx.getFromMs() == failStart ) throw new ITParseException("data-aggr-test-failure");
                ctx.getTarget().store(collection, ctx.getPeriod(), List.of(
                        DataAggregatedValue.of(TEST_DEVICE, "v", ctx.getFromMs()).with("count", 1).with("replay", ctx.isReplay())));
                calls.add(ctx.getPeriod().getValue() + ":" + ctx.getFromMs());
                return 1;
            } finally {
                if ( hour ) current.decrementAndGet();
                globalCurrent.decrementAndGet();
            }
        }

        protected long count(DataAggregationPeriod p) {
            return calls.stream().filter(c -> c.startsWith(p.getValue() + ":")).count();
        }
    }

    // Aggregators of the test collections registered before the tests (real aggregators), restored by the cleaning
    protected final EnumMap<DataCollection, DataAggregator> savedAggregators = new EnumMap<>(DataCollection.class);

    /**
     * Save the aggregators replaced by the test aggregators
     */
    protected void saveAggregators() {
        savedAggregators.clear();
        for ( DataCollection c : TEST_COLLECTIONS ) {
            DataAggregator a = dataAggregationService.getAggregator(c);
            if ( a != null && !(a instanceof TestAggregator) ) savedAggregators.put(c, a);
        }
    }

    /**
     * Put back the real aggregators once the test aggregators are removed
     */
    protected void restoreAggregators() {
        for ( DataCollection c : TEST_COLLECTIONS ) {
            if ( dataAggregationService.getAggregator(c) instanceof TestAggregator ) dataAggregationService.unregisterAggregator(c);
        }
        for ( DataAggregator a : savedAggregators.values() ) dataAggregationService.registerAggregator(a);
        savedAggregators.clear();
    }

    /**
     * Remove the test aggregators, positions, history, locks and aggregated values
     */
    public void cleanTests() {
        restoreAggregators();
        if ( savedRoles != null ) {
            try {
                User u = userCache.getUser(UsersTestsService.testNormalUserLogin);
                u.setRoles(savedRoles);
                userCache.saveUser(u);
            } catch (ITNotFoundException x) {
                commonTestsService.error("[data] Test user not found to restore its roles");
            }
            savedRoles = null;
        }
        for ( DataCollection c : TEST_COLLECTIONS ) {
            for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
                dataAggregationService.resetState(p, c);
                Param prm = paramRepository.findByParamKey(DataAggregationService.paramKey(p, c));
                if ( prm != null ) paramRepository.delete(prm);
                mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p))
                        .deleteMany(new Document(DataRawValue.F_META_DEVICE_ID, TEST_DEVICE));
            }
            mongoTemplate.remove(new Query(Criteria.where("collection").is(c)), DataAggregationJob.class);
            mongoTemplate.getCollection(c.getCollectionName()).deleteMany(new Document(DataRawValue.F_META_DEVICE_ID, TEST_DEVICE));
        }
    }

    /**
     * Run the aggregation framework tests
     * @throws ITParseException - on the first failure
     */
    public void runTests() throws ITParseException {
        commonTestsService.info("[data] Aggregation framework");
        cleanTests();
        saveAggregators();
        if ( !dataAggregationService.isEnabled() ) {
            commonTestsService.info("[data] Aggregations disabled, framework tests skipped");
            return;
        }
        long now = Now.NowUtcMs();
        long delay = dataAggregationService.readyDelayMs();
        long lastHour = DataAggregationClock.lastReadyHour(now, delay);
        long lastDay = DataAggregationClock.lastReadyDay(lastHour);
        int parallelMax = Math.max(1, dataConfig.getDataAggrParallelMax());
        int perCollection = Math.max(1, dataConfig.getDataAggrParallelPerCollection());
        TestAggregator calc = new TestAggregator(DataCollection.CALCULATION, true, 150);
        TestAggregator counter = new TestAggregator(DataCollection.COUNTER, false, 50);
        Timer calcTimer = meterRegistry.find("data_aggr_job_duration").tag("period", "hour").tag("collection", "data_raw_calc").tag("status", "success").timer();
        long timerBefore = ( calcTimer != null ) ? calcTimer.count() : 0;
        String admin = UsersTestsService.testNormalUserLogin;
        try {
            // ------------------------------------------------------------------
            // 0. Supervision reserved to the god admin: refused to a normal user, accepted once god admin
            expectRight("status for a non god admin", () -> dataAggregationStatusService.getStatus(admin));
            expectRight("jobs for a non god admin", () -> dataAggregationStatusService.getJobs(admin, null, null, null, null, null, null));
            DataAggregationReplayBody denied = new DataAggregationReplayBody();
            denied.setPeriod("hour");
            denied.setCollection("data_raw_calc");
            denied.setFromMs(lastHour);
            expectRight("replay for a non god admin", () -> dataAggregationStatusService.replay(admin, denied, commonTestsService.fakeRequest));
            expectRight("recalculation for a non god admin", () -> dataAggregationStatusService.recalculate(admin,
                    recalcBody("hour", "data_raw_calc", lastHour - H, lastHour), commonTestsService.fakeRequest));
            expectRight("status for an API key", () -> dataAggregationStatusService.getStatus("apikey_itc-test"));
            User u = userCache.getUser(admin);
            savedRoles = new ArrayList<>(u.getRoles());
            u.addRole(UsersRolesCache.StandardRoles.ROLE_GOD_ADMIN);
            userCache.saveUser(u);
            check(dataAggregationStatusService.getStatus(admin) != null, "status available to the god admin");
            commonTestsService.success("[data] Aggregation supervision reserved to the god admin verified");

            // ------------------------------------------------------------------
            // 1. Catch up: 4 hours behind (parallel collection), 3 hours behind (sequential collection), the last day
            //    ready is aggregated once all its hours are done
            setPosition(DataAggregationPeriod.HOUR, DataCollection.CALCULATION, lastHour - 4 * H);
            setPosition(DataAggregationPeriod.DAY, DataCollection.CALCULATION, lastDay - D);
            setPosition(DataAggregationPeriod.HOUR, DataCollection.COUNTER, lastHour - 3 * H);
            setPosition(DataAggregationPeriod.DAY, DataCollection.COUNTER, lastDay - D);
            dataAggregationService.registerAggregator(calc);
            dataAggregationService.registerAggregator(counter);
            runScheduler(now);
            check(calc.count(DataAggregationPeriod.HOUR) == 4, "4 hours of the parallel collection aggregated, got " + calc.count(DataAggregationPeriod.HOUR));
            check(counter.count(DataAggregationPeriod.HOUR) == 3, "3 hours of the sequential collection aggregated");
            check(position(DataAggregationPeriod.HOUR, DataCollection.CALCULATION) == lastHour, "hourly position caught up");
            check(position(DataAggregationPeriod.HOUR, DataCollection.COUNTER) == lastHour, "sequential hourly position caught up");
            check(calc.count(DataAggregationPeriod.DAY) == 1 && calc.calls.contains("day:" + lastDay), "day aggregated once when all its hours are done");
            check(position(DataAggregationPeriod.DAY, DataCollection.CALCULATION) == lastDay, "daily position caught up");
            check(counter.max.get() == 1, "hours of the sequential collection never in parallel");
            check(calc.max.get() == Math.min(parallelMax, perCollection), "parallel collection runs " + Math.min(parallelMax, perCollection) + " jobs at once, got " + calc.max.get());
            check(globalMax.get() <= parallelMax, "global parallelism limited to " + parallelMax);
            check(jobs(DataAggregationPeriod.HOUR, DataCollection.CALCULATION, DataAggregationJobStatus.SUCCESS) == 4, "4 successful jobs in the history");
            check(values(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, lastHour - 3 * H, lastHour + H) == 4, "4 aggregated values stored in the target");
            Timer t = meterRegistry.find("data_aggr_job_duration").tag("period", "hour").tag("collection", "data_raw_calc").tag("status", "success").timer();
            check(t != null && t.count() == timerBefore + 4, "job durations recorded in Prometheus");
            Document lock = mongoTemplate.getCollection(DataAggregationService.LOCKS_COLLECTION).find(new Document("_id", "hour.data_raw_calc")).first();
            check(lock != null && dataAggregationService.getRunnerId().equals(lock.getString("owner")), "job type lock held by this instance");
            commonTestsService.success("[data] Aggregation catch up, parallelism limits, history, metrics and lock verified");

            // ------------------------------------------------------------------
            // 2. Replay of a day from the parameters table (position moved back by an operator)
            calc.calls.clear();
            setPosition(DataAggregationPeriod.DAY, DataCollection.CALCULATION, lastDay - D);
            runScheduler(now);
            check(calc.count(DataAggregationPeriod.DAY) == 1 && calc.count(DataAggregationPeriod.HOUR) == 0, "only the day aggregated again");
            check(position(DataAggregationPeriod.DAY, DataCollection.CALCULATION) == lastDay, "daily position moved");
            check(values(DataCollection.CALCULATION, DataAggregationPeriod.DAY, lastDay, lastDay + D) == 1, "previous day result removed before the replay");
            commonTestsService.success("[data] Daily aggregation and replay from the parameters table verified");

            // ------------------------------------------------------------------
            // 3. Replay with the API from an hour of an aggregated day: hours and day aggregated again, no duplicate
            calc.sleepMs = 5;
            long replayFrom = lastDay + 2 * H;
            long hoursReplayed = (lastHour - replayFrom) / H + 1;
            calc.calls.clear();
            DataAggregationReplayBody body = new DataAggregationReplayBody();
            body.setPeriod("hour");
            body.setCollection("data_raw_calc");
            body.setFromMs(replayFrom + 10 * 60_000L);
            DataAggregationTypeStatusResponseItf rs = dataAggregationStatusService.replay(admin, body, commonTestsService.fakeRequest);
            check(rs.getPositionMs() != null && rs.getPositionMs() == replayFrom - H, "replay moves the position before the period");
            runScheduler(now);
            check(calc.count(DataAggregationPeriod.HOUR) == hoursReplayed, hoursReplayed + " hours aggregated again, got " + calc.count(DataAggregationPeriod.HOUR));
            check(calc.calls.contains("day:" + lastDay), "day of the replayed hours aggregated again");
            check(position(DataAggregationPeriod.HOUR, DataCollection.CALCULATION) == lastHour, "hourly position back to the expected one");
            check(position(DataAggregationPeriod.DAY, DataCollection.CALCULATION) == lastDay, "daily position back to the expected one");
            check(values(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, lastHour - 3 * H, lastHour + H) == 4, "previous results removed before the replay (no duplicate)");
            List<DataAggregationJob> lastHourJobs = mongoTemplate.find(new Query(Criteria.where("period").is(DataAggregationPeriod.HOUR)
                    .and("collection").is(DataCollection.CALCULATION).and("periodStartMs").is(lastHour)), DataAggregationJob.class);
            check(lastHourJobs.size() == 2 && lastHourJobs.stream().filter(DataAggregationJob::isReplay).count() == 1, "second aggregation of a period flagged as replay");
            commonTestsService.success("[data] Aggregation replay API verified");

            // ------------------------------------------------------------------
            // 4. Failure: the position stops before the failed period, retried after the delay
            counter.failStart = lastHour - H;
            setPosition(DataAggregationPeriod.HOUR, DataCollection.COUNTER, lastHour - 3 * H);
            runScheduler(now);
            check(position(DataAggregationPeriod.HOUR, DataCollection.COUNTER) == lastHour - 2 * H, "position stopped before the failed period");
            check(dataAggregationService.getConsecutiveFailures(DataAggregationPeriod.HOUR, DataCollection.COUNTER) == 1, "failure counted");
            List<DataAggregationJobResponseItf> failed = dataAggregationStatusService.getJobs(admin, "hour", "data_raw_counter", "failed", null, null, 10);
            check(failed.size() == 1 && "data-aggr-test-failure".equals(failed.getFirst().getError()), "failed job and its error in the history");
            DataAggregationStatusResponseItf st = dataAggregationStatusService.getStatus(admin);
            check(!st.isOk() && DataAggregationStatusService.STATE_FAILING.equals(st.getState()), "overall state failing");
            check(DataAggregationStatusService.STATE_FAILING.equals(type(st, "hour", "data_raw_counter").getState()), "job type failing");
            runScheduler(now);
            check(position(DataAggregationPeriod.HOUR, DataCollection.COUNTER) == lastHour - 2 * H, "no retry before the retry delay");
            counter.failStart = -1;
            dataAggregationService.clearRetryDelay(DataAggregationPeriod.HOUR, DataCollection.COUNTER);
            runScheduler(now);
            check(position(DataAggregationPeriod.HOUR, DataCollection.COUNTER) == lastHour, "failed period retried, position caught up");
            commonTestsService.success("[data] Aggregation failure, retry delay and recovery verified");

            // ------------------------------------------------------------------
            // 5. Status and history APIs
            st = dataAggregationStatusService.getStatus(admin);
            DataAggregationTypeStatusResponseItf hc = type(st, "hour", "data_raw_calc");
            check(st.isOk() && DataAggregationStatusService.STATE_OK.equals(st.getState()), "overall state ok, got " + st.getState());
            check(hc.isAggregator() && hc.isParallelizable() && hc.getLagMs() <= H && !hc.isLate() && hc.getPositionMs() == lastHour, "hourly job type on time");
            check(hc.getSuccessCount() > 0 && hc.getLastSuccessMs() != null && hc.getAvgDurationMs() != null && hc.getInstanceId() != null, "job type history summary");
            check(DataAggregationStatusService.STATE_IDLE.equals(type(st, "hour", "data_raw_none").getState()), "collection without aggregator idle");
            check(st.getRunning() == 0 && st.getRunningJobs().isEmpty(), "no running job");
            List<DataAggregationJobResponseItf> jobs = dataAggregationStatusService.getJobs(admin, null, "CALCULATION", null, now - D, null, 5);
            check(jobs.size() == 5, "history page limited");
            for ( int i = 1 ; i < jobs.size() ; i++ ) check(jobs.get(i - 1).getStartedMs() >= jobs.get(i).getStartedMs(), "history most recent first");
            expectParse("invalid period", "data-aggr-period-invalid", () -> dataAggregationStatusService.getJobs(admin, "week", null, null, null, null, null));
            expectParse("invalid collection", "data-aggr-collection-invalid", () -> dataAggregationStatusService.getJobs(admin, null, "{\"$ne\":1}", null, null, null, null));
            expectParse("invalid status", "data-aggr-status-invalid", () -> dataAggregationStatusService.getJobs(admin, null, null, "done", null, null, null));
            expectParse("invalid range", "data-aggr-range-invalid", () -> dataAggregationStatusService.getJobs(admin, null, null, null, now, now - 1, null));
            expectParse("invalid limit", "data-aggr-limit-invalid", () -> dataAggregationStatusService.getJobs(admin, null, null, null, null, null, 5000));
            DataAggregationReplayBody future = new DataAggregationReplayBody();
            future.setPeriod("hour");
            future.setCollection("data_raw_calc");
            future.setFromMs(now);
            expectParse("replay after the position", "data-aggr-replay-not-past", () -> dataAggregationStatusService.replay(admin, future, commonTestsService.fakeRequest));
            // data_raw_none is never aggregated: it never has a position
            future.setCollection("data_raw_none");
            future.setFromMs(lastHour);
            try {
                dataAggregationStatusService.replay(admin, future, commonTestsService.fakeRequest);
                throw new ITParseException("[data] replay without position accepted");
            } catch (ITNotFoundException x) {
                check("data-aggr-replay-no-position".equals(x.getMessage()), "replay without position rejected");
            }
            commonTestsService.success("[data] Aggregation status and history APIs verified");

            // ------------------------------------------------------------------
            // 6. Recalculation of a range: hours then their day, position unchanged, sequential collection extended to
            //    the next hour, only when the non aggregated values exist
            runScheduler(now);
            check(position(DataAggregationPeriod.HOUR, DataCollection.CALCULATION) == lastHour && position(DataAggregationPeriod.DAY, DataCollection.CALCULATION) == lastDay
                    && position(DataAggregationPeriod.HOUR, DataCollection.COUNTER) == lastHour && position(DataAggregationPeriod.DAY, DataCollection.COUNTER) == lastDay,
                    "positions on time before the recalculation");
            rawValue(DataCollection.CALCULATION, lastDay + 2 * H + 10 * 60_000L);
            rawValue(DataCollection.COUNTER, lastDay + 2 * H + 10 * 60_000L);
            calc.calls.clear();
            counter.calls.clear();
            DataAggregationRecalculateResponseItf rc = dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_calc", lastDay + 2 * H + 5, lastDay + 4 * H), commonTestsService.fakeRequest);
            check(rc.getFromMs() == lastDay + 2 * H && rc.getToMs() == lastDay + 4 * H && rc.getPeriods() == 2 && rc.getDays() == 1 && rc.getAlreadyPending() == 0,
                    "2 hours and their day queued, range aligned");
            rc = dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_calc", lastDay + 2 * H, lastDay + 4 * H), commonTestsService.fakeRequest);
            check(rc.getPeriods() == 0 && rc.getAlreadyPending() == 2, "periods already waiting not queued twice");
            rc = dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_counter", lastDay + 2 * H, lastDay + 3 * H), commonTestsService.fakeRequest);
            check(rc.getToMs() == lastDay + 4 * H && rc.getPeriods() == 2 && rc.getDays() == 1, "sequential collection: the next hour recalculated too");
            st = dataAggregationStatusService.getStatus(admin);
            check(type(st, "hour", "data_raw_calc").getPending() == 2 && type(st, "day", "data_raw_calc").getPending() == 1 && st.getPending() == 6,
                    "waiting recalculations in the status, got " + st.getPending());
            check(dataAggregationStatusService.getJobs(admin, null, null, "pending", null, null, 100).size() == 6, "waiting recalculations in the history");
            runScheduler(now);
            check(calc.calls.contains("hour:" + (lastDay + 2 * H)) && calc.calls.contains("hour:" + (lastDay + 3 * H)) && calc.calls.contains("day:" + lastDay)
                    && calc.calls.size() == 3, "hours then day recalculated, got " + calc.calls);
            check(counter.calls.contains("hour:" + (lastDay + 2 * H)) && counter.calls.contains("hour:" + (lastDay + 3 * H)) && counter.calls.contains("day:" + lastDay)
                    && counter.calls.size() == 3, "sequential hours then day recalculated, got " + counter.calls);
            check(position(DataAggregationPeriod.HOUR, DataCollection.CALCULATION) == lastHour && position(DataAggregationPeriod.DAY, DataCollection.CALCULATION) == lastDay,
                    "positions not changed by a recalculation");
            check(mongoTemplate.count(new Query(Criteria.where("recalc").is(true).and("status").is(DataAggregationJobStatus.SUCCESS)), DataAggregationJob.class) == 6
                    && dataAggregationStatusService.getJobs(admin, null, null, "pending", null, null, 100).isEmpty(), "recalculations done and traced");
            check(dataAggregationStatusService.getJobs(admin, "day", "data_raw_calc", "success", null, null, 1).getFirst().isRecalc(), "recalculation flagged in the history");
            expectParse("recalculation with an invalid range", "data-aggr-recalc-range-invalid", () ->
                    dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_calc", lastDay + 4 * H, lastDay + 2 * H), commonTestsService.fakeRequest));
            expectParse("recalculation too large", "data-aggr-recalc-too-large", () ->
                    dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_calc", lastHour - 40 * D, lastHour), commonTestsService.fakeRequest));
            expectParse("recalculation of periods not aggregated", "data-aggr-recalc-not-aggregated", () ->
                    dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_calc", lastHour + H, lastHour + 3 * H), commonTestsService.fakeRequest));
            expectParse("recalculation without aggregator", "data-aggr-no-aggregator", () ->
                    dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_none", lastDay, lastDay + H), commonTestsService.fakeRequest));
            long y2001 = java.time.Instant.parse("2001-01-01T00:00:00Z").toEpochMilli();
            try {
                dataAggregationStatusService.recalculate(admin, recalcBody("hour", "data_raw_counter", y2001, y2001 + D), commonTestsService.fakeRequest);
                throw new ITParseException("[data] recalculation without values accepted");
            } catch (ITNotFoundException x) {
                check("data-aggr-raw-not-found".equals(x.getMessage()), "recalculation without non aggregated values rejected");
            }
            commonTestsService.success("[data] Aggregation recalculation of a range verified");

            // ------------------------------------------------------------------
            // 7. Audit: successes, failure, replays and recalculations (asynchronous audit storage)
            HashSet<String> actions = new HashSet<>();
            long end = Now.NowUtcMs() + 10_000;
            while ( Now.NowUtcMs() < end && actions.size() < 4 ) {
                for ( Audit au : auditRepository.searchAuditLogs("aggregation_", now - 60_000, 0, PageRequest.of(0, 500)).getContent() ) {
                    actions.add(au.getAction());
                }
                if ( actions.size() < 4 ) Now.sleep(200);
            }
            check(actions.containsAll(List.of("aggregation_success", "aggregation_failure", "aggregation_replay", "aggregation_recalc")), "audit entries written, got " + actions);
            commonTestsService.success("[data] Aggregation audit entries verified");
        } catch (ITNotFoundException | ITRightException x) {
            throw new ITParseException("[data] aggregation test failed " + x.getMessage());
        } finally {
            cleanTests();
        }
    }

    // ==========================
    // Helpers

    @FunctionalInterface
    protected interface Call {
        void run() throws ITParseException, ITNotFoundException, ITRightException;
    }

    /**
     * Expect the god admin rights error
     */
    protected void expectRight(String label, Call c) throws ITParseException {
        try {
            c.run();
        } catch (ITRightException x) {
            if ( "data-aggr-god-admin-only".equals(x.getMessage()) ) {
                commonTestsService.success("[data] Aggregation {} rejected as expected", label);
                return;
            }
            throw new ITParseException("[data] " + label + ": unexpected " + x.getMessage());
        } catch (ITNotFoundException x) {
            throw new ITParseException("[data] " + label + ": unexpected " + x.getMessage());
        }
        commonTestsService.error("[data] Aggregation {} accepted", label);
        throw new ITParseException("[data] " + label + " accepted");
    }

    /**
     * Expect an ITParseException with the given slug
     */
    protected void expectParse(String label, String slug, Call c) throws ITParseException {
        try {
            c.run();
        } catch (ITParseException x) {
            if ( slug.equals(x.getMessage()) ) {
                commonTestsService.success("[data] Aggregation {} rejected as expected ({})", label, slug);
                return;
            }
            throw new ITParseException("[data] " + label + ": unexpected " + x.getMessage());
        } catch (ITNotFoundException | ITRightException x) {
            throw new ITParseException("[data] " + label + ": unexpected " + x.getMessage());
        }
        commonTestsService.error("[data] Aggregation {} accepted", label);
        throw new ITParseException("[data] " + label + " accepted");
    }

    protected DataAggregationRecalculateBody recalcBody(String period, String collection, long fromMs, long toMs) {
        DataAggregationRecalculateBody b = new DataAggregationRecalculateBody();
        b.setPeriod(period);
        b.setCollection(collection);
        b.setFromMs(fromMs);
        b.setToMs(toMs);
        return b;
    }

    /**
     * Store a non aggregated value of the test device (UTC: real time = aggregation time)
     */
    protected void rawValue(DataCollection c, long timeMs) {
        DataRawValue v = new DataRawValue();
        v.setDeviceId(TEST_DEVICE);
        v.setName("v");
        v.setTimeMs(timeMs);
        v.setAggregationTimeMs(timeMs);
        v.setValue(1);
        mongoTemplate.getCollection(c.getCollectionName()).insertOne(v.toDocument());
    }

    protected void check(boolean ok, String label) throws ITParseException {
        if ( ok ) return;
        commonTestsService.error("[data] Aggregation test failed: {}", label);
        throw new ITParseException("[data] aggregation test failed: " + label);
    }

    /**
     * Set a position as an operator would do in the parameters table
     */
    protected void setPosition(DataAggregationPeriod p, DataCollection c, long position) {
        Param prm = paramRepository.findByParamKey(DataAggregationService.paramKey(p, c));
        if ( prm == null ) {
            prm = new Param();
            prm.setParamKey(DataAggregationService.paramKey(p, c));
        }
        prm.setLongValue(position);
        paramRepository.save(prm);
    }

    protected long position(DataAggregationPeriod p, DataCollection c) {
        return dataAggregationService.readPosition(p, c);
    }

    /**
     * One scheduler pass and wait for the end of the jobs (a finished job launches the next periods)
     */
    protected void runScheduler(long now) throws ITParseException {
        dataAggregationService.tick(now);
        if ( !dataAggregationService.waitIdle(60_000) ) throw new ITParseException("[data] aggregation jobs not finished");
    }

    protected long jobs(DataAggregationPeriod p, DataCollection c, DataAggregationJobStatus s) {
        return mongoTemplate.count(new Query(Criteria.where("period").is(p).and("collection").is(c).and("status").is(s)), DataAggregationJob.class);
    }

    protected long values(DataCollection c, DataAggregationPeriod p, long fromMs, long toMs) {
        return mongoTemplate.getCollection(DataAggregationMongoTarget.getCollectionName(c, p)).countDocuments(new Document(DataRawValue.F_META_DEVICE_ID, TEST_DEVICE)
                .append(DataRawValue.F_TIME, new Document("$gte", new Date(fromMs)).append("$lt", new Date(toMs))));
    }

    protected DataAggregationTypeStatusResponseItf type(DataAggregationStatusResponseItf st, String period, String collection) throws ITParseException {
        for ( DataAggregationTypeStatusResponseItf t : st.getTypes() ) {
            if ( t.getPeriod().getValue().equals(period) && t.getCollection().equals(collection) ) return t;
        }
        throw new ITParseException("[data] job type " + period + " " + collection + " missing in the status");
    }
}
