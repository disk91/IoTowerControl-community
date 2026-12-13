## Aggregation framework

The framework runs the aggregations of the non aggregated data on a regular schedule, with parallelism, catch up,
replay and traceability. It does not compute the aggregates itself: each collection has its own aggregation method,
provided by an **aggregator** (`DataAggregator`). Without aggregator for a collection, nothing runs for it.

### Job types and periods

- A **job type** is a pair (period, collection): `hour` or `day` × the 6 collections of non aggregated data
  (`data_raw_none`, `data_raw_calc`, `data_raw_count`, `data_raw_count_distinct`, `data_raw_first_last`,
  `data_raw_counter`), 12 job types.
- A **job** aggregates exactly one period of one collection: one hour for the hourly jobs, one day for the daily jobs.
- The periods are aligned on the **aggregation time** (local time of the device written as UTC, see
  [Aggregation time and device timezone](README.md#aggregation-time-and-device-timezone)): the local hour 10:00 of all
  the devices is the same period, whatever their timezone.
- The daily aggregation relies on the hourly one: a day is aggregated once its 24 hours are aggregated.

### When a period is aggregated

The values of a local hour `[H, H+1h[` are received between `H - 14h` (UTC+14) and `H + 1h + 12h` (UTC-12). An hour is
**ready** when it is complete for all the devices:

```
hour ready when  now >= H + 1h + data.aggr.timezone.max.behind.hours + data.aggr.ready.margin.minutes
day D ready when the hourly position of the collection is at D + 23h
```

With the defaults (12h + 15 min), an hour is aggregated 12h15 after its end in UTC. When all the devices are in
timezones close to UTC (Europe), `data.aggr.timezone.max.behind.hours` can be reduced (0 for UTC and above): the
aggregation is then faster, but the values of devices further behind UTC arriving later would not be aggregated
(replay needed). The **expected position** of a job type is the last period ready: it is the reference to know if the
aggregation is on time.

The aggregator receives the period `[from, to[` (aggregation time) and the real time window of its values
(`rawFrom = from - 14h`, `rawTo = to + 12h`): the values are searched on the time field (time series buckets) in this
window, filtered on `aggregationTime` in `[from, to[`.

### Positions (parameters table)

The progress of each job type is stored in the parameters table `common_params` (PostgreSQL):

| `param_key` | `long_value` | `string_value` |
|---|---|---|
| `data.aggr.position.hour.data_raw_calc` | start of the last aggregated hour (ms since epoch, aggregation time) | same, ISO date (readable) |
| `data.aggr.position.day.data_raw_calc` | start of the last aggregated day | ISO date |

- The next period of a job type is `position + period`. It is launched when ready.
- First start without position: the hourly aggregation starts with the last hour ready
  (`data.aggr.initial.days.back` days before to aggregate the past), the daily one with the first day fully covered by
  the hourly aggregation.
- The position only moves over contiguous aggregated periods (parallel jobs ending in another order) and is written
  with a conditional update: a position changed in parallel (operator, other instance) is never overwritten.

### Catch up

When a job ends, the next period of its job type is launched at once, until the expected position is reached: after
a stop, a failure or a replay, the framework catches up period by period (one hour of data per job, controlled memory)
without waiting for the scheduler. The scheduler (`data.aggr.check.ms`, 1 min) launches the periods that become ready.

### Replay

It is always possible to aggregate periods again:

- **Parameters table**: set an older position, the next scheduler pass restarts from it (audited as replay):
  ```sql
  -- aggregate again the hours of data_raw_calc from 2026-12-10T00:00Z (position = the hour before)
  UPDATE common_params SET long_value = 1796857200000, string_value = '2026-12-09T23:00:00Z'
   WHERE param_key = 'data.aggr.position.hour.data_raw_calc';
  ```
- **API**: `PUT /data/1.0/aggregation/replay` `{ "period": "hour", "collection": "data_raw_calc", "fromMs": ... }`,
  same effect, the date must be at or before the position.

Before each aggregation of a period, its previous results are removed from the target (`deletePeriod`): a replay
never creates duplicates, and the aggregators have nothing to check. An hour aggregated again inside a day already
aggregated moves the daily position back before this day: the day is aggregated again once its hours are done. A job of
a period already aggregated successfully is flagged `replay` in the history.

### Parallelism

- `data.aggr.parallel.max` (2): jobs running at the same time on an instance, all the job types.
- `data.aggr.parallel.per.collection` (2): periods of the same job type running at the same time, only when the
  aggregator is `isParallelizable()` (the aggregation of a period does not need the result of the previous one, ex:
  sum, min, max). Otherwise the periods of the job type run one after the other (ex: counter increase computed from
  the last value of the previous period).
- Several instances: each job type runs on one instance at a time, the one holding its lock (`data_aggr_locks`, lease
  `data.aggr.lock.lease.s` renewed by the scheduler). The job types can be spread over the instances. An instance
  stopped without releasing its locks is replaced after the lease; the jobs it left running are marked `aborted`.

### Failures

A failed job (exception of the aggregator or of the target) is traced (history, metric, audit, error log), the
position stays before the failed period and the job type waits `data.aggr.retry.minutes` (15) before retrying it. The
following periods are not aggregated meanwhile (the position is never moved over a missing period). A job interrupted
by the stop of the instance is `aborted` and done again at the next start.

### Traceability

**History** (`data_aggr_jobs`, MongoDB, kept `data.aggr.history.days` days): one entry per job, created when it starts
(`running`), updated when it ends: period, collection, period start / end, status (`running`, `success`, `failed`,
`aborted`), replay, instance, start, end, duration, values stored, error slug.

**Prometheus** (tags `period`, `collection`):

| Metric | Type | Usage |
|---|---|---|
| `data_aggr_job_duration_seconds{status=success\|failed}` | timer | Count, total and max duration of the jobs |
| `data_aggr_items_total` | counter | Aggregated values stored |
| `data_aggr_lag_seconds` | gauge | Delay behind the expected position, NaN without aggregator (computed by all the instances) |
| `data_aggr_running` | gauge | Jobs running on this instance |
| `data_aggr_consecutive_failures` | gauge | Consecutive failed jobs on this instance |
| `data_aggr_running_total` | gauge | Jobs running on this instance, all the job types |

Examples: average duration `rate(data_aggr_job_duration_seconds_sum[1h]) / rate(data_aggr_job_duration_seconds_count[1h])`,
alert on `max(data_aggr_lag_seconds) > 3600` or `increase(data_aggr_job_duration_seconds_count{status="failed"}[1h]) > 0`.

**Audit** (module `data`): `aggregation_success` for each successful job (`data.aggr.audit.success`, true),
`aggregation_failure` for each failed job, `aggregation_replay` for each replay (parameters table, API with the
requester, or day replayed after its hours).

### Supervision APIs

Reserved to the god admin: `ROLE_LOGIN_COMPLETE` and `ROLE_GOD_ADMIN`, API key sessions (`ROLE_LOGIN_API`)
refused. The service checks the role again through the users module (`UserCommon.getUserWithRolesAndGroups`), so a
role removed during a session is refused at once (`403 data-aggr-god-admin-only`, warning log).
Front-end usage: skill [skills/skill_data_aggregation](skills/skill_data_aggregation/SKILL.md).

| Method | Path | Usage |
|---|---|---|
| GET | `/data/1.0/aggregation/status` | Overall state and detail per job type (`DataAggregationStatusResponseItf`) |
| GET | `/data/1.0/aggregation/jobs` | History, most recent first, filters `period`, `collection`, `status`, `from`, `to`, `limit` (100, max 1000) |
| PUT | `/data/1.0/aggregation/replay` | Replay a job type from a period (`DataAggregationReplayBody`) |

The status is made for a quick display: `ok` (boolean) and `state`, the worst of the job types having an aggregator:

| State | Meaning |
|---|---|
| `ok` | All the job types are on time (delay below `data.aggr.late.tolerance.minutes`) and their last job succeeded |
| `late` | A job type is behind its expected position by more than the tolerance (catching up or blocked) |
| `failing` | The last job of a job type failed (retried after the delay) |
| `idle` | No aggregator registered (`ok` is true) |
| `disabled` | Aggregations disabled or target not available |

Per job type: `state` (also `waiting`: aggregator registered, no position yet), `positionMs`, `expectedMs`, `lagMs`,
`lagPeriods` (periods to aggregate), `running`, `lastStatus`, `lastError`, `lastSuccessMs`, `lastFailureMs`,
`successCount` / `failureCount` / `avgDurationMs` over the history, `instanceId` handling it. `runningJobs` lists the
jobs running on all the instances. The status reads the 12 positions, the locks and one aggregation of the history.

### Target

The aggregated values are stored by a `DataAggregationTarget`, selected with `data.aggr.target`:

- `mongo` (`DataAggregationMongoTarget`): time series collections `data_hour_<suffix>` / `data_day_<suffix>` (suffix of
  `data_raw_<suffix>`), document `{ time: start of the period (aggregation time), meta: { deviceId, name }, <results> }`,
  same index and shard key as the non aggregated data `{ meta.deviceId, meta.name, time }`, bucket span
  `data.aggr.hour.bucket.span.hours` (168) / `data.aggr.day.bucket.span.hours` (8760).
- `file`: reserved, not implemented (the aggregations are disabled with an error log when selected). A new target is a
  Spring bean implementing `DataAggregationTarget` (`init`, `deletePeriod`, `store`, `forEach`).

### Writing an aggregator

```java
@Service
public class CalcAggregator implements DataAggregator {

    @Override
    public DataCollection getCollection() { return DataCollection.CALCULATION; }

    // Sum / min / max / avg of a period do not depend on the previous period
    @Override
    public boolean isParallelizable() { return true; }

    @Override
    public long aggregate(DataAggregationContext ctx) throws ITParseException {
        // HOUR: read data_raw_calc with time in [ctx.getRawFromMs(), ctx.getRawToMs()[ and aggregationTime in
        // [ctx.getFromMs(), ctx.getToMs()[, DAY: read the hourly values with ctx.getTarget().forEach(..., HOUR, ...)
        // compute, then ctx.getTarget().store(getCollection(), ctx.getPeriod(), values)
        // stop early when ctx.isStopRequested()
        return storedValues;
    }
}
```

The bean is registered automatically at start. The results of the period have already been removed when `aggregate`
is called; an `ITParseException` (short slug) marks the job failed.

### Configuration (`data.properties`)

| Key | Default | Usage |
|---|---|---|
| `data.aggr.enabled` | true | Run the aggregation jobs on this instance |
| `data.aggr.target` | mongo | Target of the aggregated values (`file` reserved) |
| `data.aggr.check.ms` | 60000 | Scheduler period |
| `data.aggr.parallel.max` | 2 | Jobs running in parallel on an instance |
| `data.aggr.parallel.per.collection` | 2 | Periods of a parallelizable job type running in parallel |
| `data.aggr.timezone.max.behind.hours` | 12 | Largest timezone shift behind UTC of the devices |
| `data.aggr.ready.margin.minutes` | 15 | Margin after the end of a period (late frames, asynchronous storage) |
| `data.aggr.initial.days.back` | 0 | First start: days aggregated before the last period ready |
| `data.aggr.late.tolerance.minutes` | 60 | Delay behind the expected position before `late` |
| `data.aggr.retry.minutes` | 15 | Delay before retrying a failed period |
| `data.aggr.lock.lease.s` | 300 | Lease of the lock of a job type |
| `data.aggr.history.days` | 30 | Retention of the job history |
| `data.aggr.audit.success` | true | Audit each successful job (failures always audited) |
| `data.aggr.hour.bucket.span.hours` | 168 | Bucket span of the hourly collections, at creation |
| `data.aggr.day.bucket.span.hours` | 8760 | Bucket span of the daily collections, at creation |

### Not yet implemented

- The aggregators of the collections (aggregation methods).
- The on the fly aggregation of the recent non aggregated data and the query API on the aggregated data
  (`DataResolution.HOUR` / `DAY` stay unavailable).
- The file target.
