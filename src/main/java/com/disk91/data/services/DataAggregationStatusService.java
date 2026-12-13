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
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.data.api.interfaces.DataAggregationJobResponseItf;
import com.disk91.data.api.interfaces.DataAggregationReplayBody;
import com.disk91.data.api.interfaces.DataAggregationStatusResponseItf;
import com.disk91.data.api.interfaces.DataAggregationTypeStatusResponseItf;
import com.disk91.data.config.DataConfig;
import java.time.Instant;
import com.disk91.audit.integration.AuditIntegration;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.data.config.ActionCatalog;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.api.interfaces.DataAggregationRecalculateResponseItf;
import com.disk91.data.api.interfaces.DataAggregationRecalculateBody;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataAggregationJob;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UsersRolesCache;
import jakarta.servlet.http.HttpServletRequest;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Status of the aggregations for the APIs: overall state (quick display), progress of each job type, running jobs,
 * history of the jobs, replay
 */
@Service
public class DataAggregationStatusService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String STATE_OK = "ok";
    public static final String STATE_LATE = "late";
    public static final String STATE_FAILING = "failing";
    public static final String STATE_WAITING = "waiting";
    public static final String STATE_IDLE = "idle";
    public static final String STATE_DISABLED = "disabled";

    protected static final int JOBS_DEFAULT_LIMIT = 100;
    protected static final int JOBS_MAX_LIMIT = 1000;

    @Autowired
    protected DataAggregationService dataAggregationService;

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected UserCommon userCommon;

    @Autowired
    protected AuditIntegration auditIntegration;

    /**
     * Verify the requester is a god admin: the role is read again by the users module (not trusted from the session
     * token), API keys are never accepted
     * @param requester - login of the requester
     * @throws ITRightException - when the requester is not an active god admin user
     */
    protected void checkGodAdmin(String requester) throws ITRightException {
        if ( requester == null || User.isApiKey(requester) ) {
            log.warn("[data] Aggregation supervision requested with an API key or without login");
            throw new ITRightException("data-aggr-god-admin-only");
        }
        try {
            userCommon.getUserWithRolesAndGroups(requester, UsersRolesCache.StandardRoles.ROLE_GOD_ADMIN.getRoleName(), null, null, false);
        } catch (ITNotFoundException | ITRightException x) {
            log.warn("[data] Aggregation supervision refused to {}, not a god admin", requester);
            throw new ITRightException("data-aggr-god-admin-only");
        }
    }

    /**
     * Get the state of the aggregations: overall state, running jobs and the progress of each job type (position,
     * expected position, delay, last jobs). Computed from the positions, the locks and one aggregation of the history.
     * @param requester - login of the requester, must be a god admin
     * @return the status
     * @throws ITRightException - the requester is not a god admin
     */
    public DataAggregationStatusResponseItf getStatus(String requester) throws ITRightException {
        checkGodAdmin(requester);
        long now = Now.NowUtcMs();
        long delay = dataAggregationService.readyDelayMs();
        long tolerance = Math.max(0, dataConfig.getDataAggrLateToleranceMinutes()) * 60_000L;
        DataAggregationStatusResponseItf r = new DataAggregationStatusResponseItf();
        r.setNowMs(now);
        r.setTarget(dataConfig.getDataAggrTarget());
        r.setReadyDelayMs(delay);

        Map<String, Document> history = historySummary(now);
        Map<String, String> owners = lockOwners(now);

        // Running jobs, all the instances
        List<DataAggregationJob> running = mongoTemplate.find(new Query(Criteria.where("status").is(DataAggregationJobStatus.RUNNING))
                .with(Sort.by(Sort.Direction.ASC, "startedMs")).limit(JOBS_MAX_LIMIT), DataAggregationJob.class);
        for ( DataAggregationJob j : running ) r.getRunningJobs().add(DataAggregationJobResponseItf.from(j));
        r.setRunning(running.size());

        boolean anyAggregator = false, anyLate = false, anyFailing = false;
        long maxLag = 0;
        int pending = 0;
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            long expected = DataAggregationClock.expectedPosition(p, now, delay);
            for ( DataCollection c : DataCollection.values() ) {
                DataAggregationTypeStatusResponseItf t = buildType(p, c, expected, tolerance, history.get(p.name() + "." + c.name()), owners);
                r.getTypes().add(t);
                pending += t.getPending();
                if ( !t.isAggregator() ) continue;
                anyAggregator = true;
                maxLag = Math.max(maxLag, t.getLagMs());
                if ( STATE_FAILING.equals(t.getState()) ) anyFailing = true;
                if ( STATE_LATE.equals(t.getState()) ) anyLate = true;
            }
        }
        r.setMaxLagMs(maxLag);
        r.setPending(pending);
        if ( !dataAggregationService.isEnabled() ) r.setState(STATE_DISABLED);
        else if ( !anyAggregator ) r.setState(STATE_IDLE);
        else if ( anyFailing ) r.setState(STATE_FAILING);
        else if ( anyLate ) r.setState(STATE_LATE);
        else r.setState(STATE_OK);
        r.setOk(STATE_OK.equals(r.getState()) || STATE_IDLE.equals(r.getState()));
        return r;
    }

    /**
     * Build the status of one job type
     * @param p - period
     * @param c - collection
     * @param expected - expected position
     * @param tolerance - delay accepted before late (ms)
     * @param h - history summary of the job type, null when no job
     * @param owners - lock owners by job type key
     * @return the status
     */
    protected DataAggregationTypeStatusResponseItf buildType(DataAggregationPeriod p, DataCollection c, long expected, long tolerance,
                                                             Document h, Map<String, String> owners) {
        DataAggregationTypeStatusResponseItf t = new DataAggregationTypeStatusResponseItf();
        t.setPeriod(p);
        t.setCollection(c.getCollectionName());
        DataAggregator a = dataAggregationService.getAggregator(c);
        t.setAggregator(a != null);
        t.setParallelizable(a != null && a.isParallelizable());
        t.setExpectedMs(expected);
        t.setInstanceId(owners.get(p.getValue() + "." + c.getCollectionName()));
        long pos = dataAggregationService.readPosition(p, c);
        if ( pos >= 0 ) {
            t.setPositionMs(pos);
            t.setLagMs(DataAggregationClock.lagMs(pos, expected));
            t.setLagPeriods(t.getLagMs() / p.getDurationMs());
            t.setLate(a != null && t.getLagMs() > tolerance);
        }
        if ( h != null ) {
            t.setRunning(num(h.get("running")).intValue());
            t.setPending(num(h.get("pending")).intValue());
            t.setSuccessCount(num(h.get("success")).longValue());
            t.setFailureCount(num(h.get("failed")).longValue());
            if ( h.get("lastSuccessMs") instanceof Number n ) t.setLastSuccessMs(n.longValue());
            if ( h.get("lastFailureMs") instanceof Number n ) t.setLastFailureMs(n.longValue());
            if ( h.get("avgDurationMs") instanceof Number n ) t.setAvgDurationMs(Math.round(n.doubleValue()));
            Document last = h.get("last", Document.class);
            if ( last != null ) {
                t.setLastStatus(statusOf(last.getString("status")));
                if ( t.getLastStatus() == DataAggregationJobStatus.FAILED ) t.setLastError(last.getString("error"));
            }
        }
        if ( a == null ) t.setState(STATE_IDLE);
        else if ( t.getPositionMs() == null ) t.setState(STATE_WAITING);
        else if ( t.getLastStatus() == DataAggregationJobStatus.FAILED ) t.setState(STATE_FAILING);
        else if ( t.isLate() ) t.setState(STATE_LATE);
        else t.setState(STATE_OK);
        return t;
    }

    /**
     * Summary of the history per job type, in one aggregation: last job, running jobs, successes, failures, last
     * success / failure, average duration
     * @param now - current time
     * @return the summaries by "<PERIOD>.<COLLECTION>" (enum names)
     */
    protected Map<String, Document> historySummary(long now) {
        long from = now - Math.max(1, dataConfig.getDataAggrHistoryDays()) * DataAggregationClock.DAY_MS;
        List<Document> pipeline = List.of(
                new Document("$match", new Document("startedMs", new Document("$gte", from))
                        .append("status", new Document("$ne", DataAggregationJobStatus.PENDING.name()))),
                new Document("$sort", new Document("startedMs", -1)),
                new Document("$group", new Document("_id", new Document("period", "$period").append("collection", "$collection"))
                        .append("last", new Document("$first", "$$ROOT"))
                        .append("running", sumIf(DataAggregationJobStatus.RUNNING))
                        .append("success", sumIf(DataAggregationJobStatus.SUCCESS))
                        .append("failed", sumIf(DataAggregationJobStatus.FAILED))
                        .append("lastSuccessMs", new Document("$max", valueIf(DataAggregationJobStatus.SUCCESS, "$endedMs")))
                        .append("lastFailureMs", new Document("$max", valueIf(DataAggregationJobStatus.FAILED, "$endedMs")))
                        .append("avgDurationMs", new Document("$avg", valueIf(DataAggregationJobStatus.SUCCESS, "$durationMs"))))
        );
        // Recalculations waiting, whatever their request time
        List<Document> pendingPipeline = List.of(
                new Document("$match", new Document("status", DataAggregationJobStatus.PENDING.name())),
                new Document("$group", new Document("_id", new Document("period", "$period").append("collection", "$collection"))
                        .append("pending", new Document("$sum", 1)))
        );
        HashMap<String, Document> r = new HashMap<>();
        try {
            for ( Document d : mongoTemplate.getCollection(DataAggregationJob.COLLECTION).aggregate(pipeline) ) {
                Document id = d.get("_id", Document.class);
                r.put(id.getString("period") + "." + id.getString("collection"), d);
            }
            for ( Document d : mongoTemplate.getCollection(DataAggregationJob.COLLECTION).aggregate(pendingPipeline) ) {
                Document id = d.get("_id", Document.class);
                r.computeIfAbsent(id.getString("period") + "." + id.getString("collection"), k -> new Document()).append("pending", d.get("pending"));
            }
        } catch (Exception x) {
            log.error("[data] Aggregation history summary failed: {}", x.getClass().getSimpleName());
        }
        return r;
    }

    protected static Document sumIf(DataAggregationJobStatus s) {
        return new Document("$sum", new Document("$cond", List.of(new Document("$eq", List.of("$status", s.name())), 1, 0)));
    }

    protected static Document valueIf(DataAggregationJobStatus s, String field) {
        // null is ignored by $max / $avg (List.of refuses null values)
        return new Document("$cond", Arrays.asList(new Document("$eq", List.of("$status", s.name())), field, null));
    }

    protected static Number num(Object o) {
        return ( o instanceof Number n ) ? n : 0;
    }

    protected static DataAggregationJobStatus statusOf(String name) {
        if ( name == null ) return null;
        try {
            return DataAggregationJobStatus.valueOf(name);
        } catch (IllegalArgumentException x) {
            return null;
        }
    }

    /**
     * Instances holding the locks of the job types
     * @param now - current time
     * @return the instance id by job type key (<period>.<collection name>), expired locks excluded
     */
    protected Map<String, String> lockOwners(long now) {
        HashMap<String, String> r = new HashMap<>();
        for ( Document d : mongoTemplate.getCollection(DataAggregationService.LOCKS_COLLECTION).find() ) {
            if ( d.get("untilMs") instanceof Number n && n.longValue() >= now ) r.put(d.getString("_id"), d.getString("instanceId"));
        }
        return r;
    }

    /**
     * Get the history of the aggregation jobs, most recent first
     * @param requester - login of the requester, must be a god admin
     * @param period - hour or day, all when null
     * @param collection - collection name, all when null
     * @param status - job status, all when null
     * @param fromMs - jobs started from (ms since epoch), optional
     * @param toMs - jobs started until (ms since epoch), optional
     * @param limit - maximum number of jobs (default 100, max 1000)
     * @return the jobs
     * @throws ITParseException - invalid period, collection, status, time range or limit
     * @throws ITRightException - the requester is not a god admin
     */
    public List<DataAggregationJobResponseItf> getJobs(String requester, String period, String collection, String status, Long fromMs, Long toMs, Integer limit)
            throws ITParseException, ITRightException {
        checkGodAdmin(requester);
        Criteria cr = new Criteria();
        if ( period != null && !period.isEmpty() ) cr = cr.and("period").is(parsePeriod(period));
        if ( collection != null && !collection.isEmpty() ) cr = cr.and("collection").is(parseCollection(collection));
        if ( status != null && !status.isEmpty() ) {
            DataAggregationJobStatus s = DataAggregationJobStatus.fromValue(status);
            if ( s == null ) throw new ITParseException("data-aggr-status-invalid");
            cr = cr.and("status").is(s);
        }
        if ( (fromMs != null && fromMs < 0) || (toMs != null && toMs < 0) || (fromMs != null && toMs != null && toMs < fromMs) ) {
            throw new ITParseException("data-aggr-range-invalid");
        }
        if ( fromMs != null || toMs != null ) {
            Criteria t = cr.and("startedMs");
            if ( fromMs != null ) t = t.gte(fromMs);
            if ( toMs != null ) t.lte(toMs);
        }
        int max = ( limit != null ) ? limit : JOBS_DEFAULT_LIMIT;
        if ( max < 1 || max > JOBS_MAX_LIMIT ) throw new ITParseException("data-aggr-limit-invalid");
        Query q = new Query(cr).with(Sort.by(Sort.Direction.DESC, "startedMs")).limit(max);
        ArrayList<DataAggregationJobResponseItf> r = new ArrayList<>();
        for ( DataAggregationJob j : mongoTemplate.find(q, DataAggregationJob.class) ) r.add(DataAggregationJobResponseItf.from(j));
        return r;
    }

    /**
     * Replay the aggregation of a collection from a period: the position is moved before it, the periods are
     * aggregated again by the scheduler (their previous results are removed first). Replaying hours also replays the
     * days containing them.
     * @param requester - who requests the replay (audit)
     * @param body - period, collection, first period to aggregate again
     * @param req - request, for the logs
     * @return the status of the job type after the change
     * @throws ITParseException - invalid period, collection or date, or date after the position
     * @throws ITNotFoundException - the job type has not started (no position)
     * @throws ITRightException - the requester is not a god admin
     */
    public DataAggregationTypeStatusResponseItf replay(String requester, DataAggregationReplayBody body, HttpServletRequest req)
            throws ITParseException, ITNotFoundException, ITRightException {
        checkGodAdmin(requester);
        if ( body == null ) throw new ITParseException("data-aggr-replay-from-invalid");
        DataAggregationPeriod p = parsePeriod(body.getPeriod());
        DataCollection c = parseCollection(body.getCollection());
        long now = Now.NowUtcMs();
        if ( body.getFromMs() == null || body.getFromMs() < 0 || body.getFromMs() > now ) throw new ITParseException("data-aggr-replay-from-invalid");
        long pos = dataAggregationService.readPosition(p, c);
        if ( pos < 0 ) throw new ITNotFoundException("data-aggr-replay-no-position");
        long from = DataAggregationClock.floor(body.getFromMs(), p);
        // A replay moves the position back, never forward (periods would be skipped)
        if ( from > pos ) throw new ITParseException("data-aggr-replay-not-past");
        dataAggregationService.replay(p, c, from, requester);
        log.info("[data] Aggregation {} of {} replay requested by {} from {}", p.getValue(), c.getCollectionName(), requester, from);
        long delay = dataAggregationService.readyDelayMs();
        return buildType(p, c, DataAggregationClock.expectedPosition(p, now, delay), Math.max(0, dataConfig.getDataAggrLateToleranceMinutes()) * 60_000L,
                historySummary(now).get(p.name() + "." + c.name()), lockOwners(now));
    }

    /**
     * Request the recalculation of the periods of a job type over a range, without changing its position. Hourly:
     * the hours, then the days already aggregated containing them. Accepted only when the non aggregated values of the
     * range are still available (retention) and exist. For an aggregator using the previous period (not
     * parallelizable, ex: counter), the period following the range is recalculated too. The jobs run asynchronously.
     * @param requester - login of the requester, must be a god admin (audit)
     * @param body - period, collection, range
     * @param req - request, for the logs
     * @return the periods queued
     * @throws ITParseException - invalid period, collection or range, range too large or not yet aggregated,
     *                            aggregations disabled or no aggregator
     * @throws ITNotFoundException - the non aggregated values of the range are no longer available or do not exist
     * @throws ITRightException - the requester is not a god admin
     */
    public DataAggregationRecalculateResponseItf recalculate(String requester, DataAggregationRecalculateBody body, HttpServletRequest req)
            throws ITParseException, ITNotFoundException, ITRightException {
        checkGodAdmin(requester);
        if ( body == null ) throw new ITParseException("data-aggr-recalc-range-invalid");
        DataAggregationPeriod p = parsePeriod(body.getPeriod());
        DataCollection c = parseCollection(body.getCollection());
        if ( !dataAggregationService.isEnabled() ) throw new ITParseException("data-aggr-disabled");
        DataAggregator a = dataAggregationService.getAggregator(c);
        if ( a == null ) throw new ITParseException("data-aggr-no-aggregator");

        long now = Now.NowUtcMs();
        if ( body.getFromMs() == null || body.getToMs() == null || body.getFromMs() < 0 || body.getToMs() <= body.getFromMs() ) {
            throw new ITParseException("data-aggr-recalc-range-invalid");
        }
        long dur = p.getDurationMs();
        long from = DataAggregationClock.floor(body.getFromMs(), p);
        long end = DataAggregationClock.ceil(body.getToMs(), p);
        if ( end - from > Math.max(1, dataConfig.getDataAggrRecalcMaxDays()) * DataAggregationClock.DAY_MS ) {
            throw new ITParseException("data-aggr-recalc-too-large");
        }

        // Only the periods already aggregated are recalculated, the next ones are done by the scheduler
        long pos = dataAggregationService.readPosition(p, c);
        if ( pos < 0 || from > pos ) throw new ITParseException("data-aggr-recalc-not-aggregated");
        end = Math.min(end, pos + dur);
        // The period following the range uses the result of its last period (ex: last value of a counter)
        if ( !a.isParallelizable() && end <= pos ) end += dur;

        // The non aggregated values must still be there: a recalculation without them would remove the aggregates
        if ( !DataAggregationClock.isRawRetained(from, now, dataConfig.getDataRawRetentionDays()) ) {
            log.warn("[data] Aggregation recalculation of {} from {} refused, non aggregated values expired", c.getCollectionName(), from);
            throw new ITNotFoundException("data-aggr-raw-expired");
        }
        if ( !hasRawValues(c, from, end) ) throw new ITNotFoundException("data-aggr-raw-not-found");

        int[] q = dataAggregationService.queueRecalculation(p, c, from, end, requester);
        DataAggregationRecalculateResponseItf r = new DataAggregationRecalculateResponseItf();
        r.setPeriod(p);
        r.setCollection(c.getCollectionName());
        r.setFromMs(from);
        r.setToMs(end);
        r.setPeriods(q[0]);
        r.setAlreadyPending(q[1]);

        // Hourly: the days already aggregated containing the hours are recalculated after them
        if ( p == DataAggregationPeriod.HOUR ) {
            long dayPos = dataAggregationService.readPosition(DataAggregationPeriod.DAY, c);
            long dayFrom = DataAggregationClock.floor(from, DataAggregationPeriod.DAY);
            long dayEnd = Math.min(DataAggregationClock.ceil(end, DataAggregationPeriod.DAY), dayPos + DataAggregationClock.DAY_MS);
            if ( dayPos >= 0 && dayEnd > dayFrom ) {
                r.setDays(dataAggregationService.queueRecalculation(DataAggregationPeriod.DAY, c, dayFrom, dayEnd, requester)[0]);
            }
        }

        auditIntegration.auditLog(
                ModuleCatalog.Modules.DATA,
                ActionCatalog.getActionName(ActionCatalog.Actions.AGGREGATION_RECALC),
                requester,
                "Aggregation {1} of {2} recalculation requested from {3} to {4}, {5} periods, {6} days",
                new String[]{ p.getValue(), c.getCollectionName(), Instant.ofEpochMilli(from).toString(), Instant.ofEpochMilli(end).toString(),
                        "" + r.getPeriods(), "" + r.getDays() }
        );
        log.info("[data] Aggregation {} of {} recalculation requested by {} from {} to {}: {} periods, {} days",
                p.getValue(), c.getCollectionName(), requester, Instant.ofEpochMilli(from), Instant.ofEpochMilli(end), r.getPeriods(), r.getDays());
        return r;
    }

    /**
     * True when the collection has non aggregated values in the periods [fromMs, endMs[ (aggregation time)
     * @param c - collection
     * @param fromMs - start (aggregation time)
     * @param endMs - end (aggregation time)
     * @return true when at least one value exists
     */
    protected boolean hasRawValues(DataCollection c, long fromMs, long endMs) {
        Query q = new Query(Criteria.where(DataRawValue.F_TIME).gte(new Date(DataAggregationClock.rawFromMs(fromMs))).lt(new Date(DataAggregationClock.rawToMs(endMs)))
                .and(DataRawValue.F_AGGREGATION_TIME).gte(new Date(fromMs)).lt(new Date(endMs)));
        return mongoTemplate.exists(q, c.getCollectionName());
    }

    /**
     * Parse a period
     * @param v - hour or day
     * @return the period
     * @throws ITParseException - unknown period
     */
    protected static DataAggregationPeriod parsePeriod(String v) throws ITParseException {
        DataAggregationPeriod p = DataAggregationPeriod.fromValue(v);
        if ( p == null ) throw new ITParseException("data-aggr-period-invalid");
        return p;
    }

    /**
     * Parse a collection, by collection name (data_raw_calc) or enum name (CALCULATION)
     * @param v - collection
     * @return the collection
     * @throws ITParseException - unknown collection
     */
    protected static DataCollection parseCollection(String v) throws ITParseException {
        if ( v != null ) {
            for ( DataCollection c : DataCollection.values() ) {
                if ( c.getCollectionName().equalsIgnoreCase(v) || c.name().equalsIgnoreCase(v) ) return c;
            }
        }
        throw new ITParseException("data-aggr-collection-invalid");
    }
}
