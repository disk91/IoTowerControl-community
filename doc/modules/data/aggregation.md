## Aggregation framework

The framework runs the aggregations of the non aggregated data on a regular schedule, with parallelism, catch up,
replay and traceability. It does not compute the aggregates itself: each collection has its own aggregation method,
provided by an **aggregator** (`DataAggregator`). Without aggregator for a collection, nothing runs for it.

### Automatic start

Nothing has to be launched by hand: at start, the aggregators (Spring beans implementing `DataAggregator`, ex:
`DataCounterAggregator`) are registered, then the scheduler (`@Scheduled`, first pass 1 minute after the start, then
every `data.aggr.check.ms`) takes the locks, creates the positions of the job types without position and launches the
periods ready. Only `data.aggr.enabled=false`, a target not available or the functional tests (they drive the
scheduler themselves) prevent it. Logs at start: `Aggregator DataCounterAggregator registered for data_raw_counter`,
`Aggregation framework initialized ...`, then on the first pass `Aggregation hour of data_raw_counter handled by this
instance` and `Aggregation hour of data_raw_counter starts after <date>`.

### Job types and periods

- A **job type** is a pair (period, collection): `hour` or `day` × the 7 collections of non aggregated data
  (`data_raw_none`, `data_raw_calc`, `data_raw_count`, `data_raw_count_distinct`, `data_raw_first_last`,
  `data_raw_counter`, `data_raw_compact`), 14 job types. `data_raw_none` is never aggregated (explicit choice); the
  compaction of `data_raw_compact` (aggregator to come) shows `idle` until it exists.
- A **job** aggregates exactly one period of one collection: one hour for the hourly jobs, one day for the daily jobs.
- The periods are aligned on the **aggregation time** (local time of the device written as UTC, see
  [Aggregation time and device timezone](README.md#aggregation-time-and-device-timezone)): the local hour 10:00 of all
  the devices is the same period, whatever their timezone.
- The daily aggregation relies on the hourly one: a day is aggregated once its 24 hours are aggregated.

### When a period is aggregated

The values of a local hour `[H, H+1h[` are received between `H - 14h` (UTC+14) and `H + 1h + 12h` (UTC-12). An hour is
**ready** when it is complete for all the devices:

```
hour ready when  now >= H + 1h + max(data.aggr.timezone.max.behind.hours + data.aggr.ready.margin.minutes,
                                     data.aggr.ready.min.age.hours)
day D ready when the hourly position of the collection is at D + 23h
```

With the defaults, an hour is aggregated **48 hours after its end** (`data.aggr.ready.min.age.hours`): the aggregation
works on complete data for all the timezones (12h15 would be enough for UTC-12) with a large margin for the late frames
(network retries, devices storing their frames while offline, asynchronous storage): a counter value received late in
an hour already aggregated would otherwise be missing from its increase until a replay. The minimum age can be reduced down to the
timezone delay (12h15) to get the aggregates sooner. When all the devices are in timezones close to UTC (Europe),
`data.aggr.timezone.max.behind.hours` can also be reduced: the values of devices further behind UTC arriving later
would then need a replay. The **expected position** of a job type is the last period ready: it is the reference to know
if the aggregation is on time.

Periods of devices whose offset is not a whole number of hours (Kolkata +5:30, Kathmandu +5:45, St John's -3:30) are
handled the same way: their local hour 10:00-11:00 is 04:30Z-05:30Z for Kolkata, its values all have an
`aggregationTime` in `[10:00Z, 11:00Z[` and are aggregated in the hour 10:00 of the aggregation time.

The retention of the non aggregated data (`data.raw.retention.days`) must stay well above this delay (and the counter
lookback): values removed before their aggregation are lost for it. The non aggregated data are returned by the query
API up to `data.query.raw.max.hours` (72): with 48 hours, the aggregates of a period exist before it leaves this window.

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

### Recalculation of a range

A replay moves the position back and aggregates again everything up to now. To aggregate again only a range (late
frames received for some hours, data corrected, aggregation method fixed), request a **recalculation**:
`POST /data/1.0/aggregation/recalculate` `{ "period": "hour", "collection": "data_raw_counter", "fromMs": ..., "toMs": ... }`.

- The range `[fromMs, toMs[` (aggregation time) is rounded to the periods; at most `data.aggr.recalc.max.days` (31)
  days. Only the periods already aggregated are recalculated (the end is limited to the position): the following ones
  are done by the scheduler. A range starting after the position is refused (`data-aggr-recalc-not-aggregated`).
- **Accepted only when the non aggregated values are available**: refused with `404 data-aggr-raw-expired` when the
  range (from 14 hours before it, UTC+14 devices) is older than the retention `data.raw.retention.days` (the values
  are or will be removed by MongoDB), and `404 data-aggr-raw-not-found` when the collection has no value in the range.
  Without these values the recalculation would remove the aggregates and store nothing.
- One **waiting job** (`pending`) per period is stored in the history (`recalc: true`, login of the requester), a
  period already waiting is not queued twice. The jobs are run by the instance holding the lock of the job type
  (several instances, restart: nothing is lost), oldest period first, with the slots left by the progression (the on
  time aggregation comes first), within the same parallelism limits. Each job removes the previous results of its
  period and aggregates it again, like any job (history, metrics, audit).
- The **position is not changed**. A failed recalculation is `failed` in the history and not retried (request it
  again); a recalculation interrupted by the stop of the instance is waiting again. A waiting period that is no longer
  aggregated (position moved back by a replay meanwhile) is closed (`aborted`, `data-aggr-recalc-replayed`): the
  progression aggregates it.
- **Hourly** recalculation also queues the days already aggregated containing the hours: a day is recalculated once
  none of its hours is waiting or running.
- An aggregator **not parallelizable** uses the result of the previous period (counter, first / last increase: last value): the period
  following the range is recalculated too, when it is aggregated, so that its start value is the recalculated one.
- Audited (`aggregation_recalc`) with the requester, range and number of periods.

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
(`running`), updated when it ends: period, collection, period start / end, status (`pending` for a recalculation
waiting, `running`, `success`, `failed`, `aborted`), replay, recalc, instance, start, end, duration, values stored,
error slug.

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
requester, or day replayed after its hours), `aggregation_recalc` for each recalculation request.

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
| POST | `/data/1.0/aggregation/recalculate` | Recalculate a range of a job type (`DataAggregationRecalculateBody`), `202` with `DataAggregationRecalculateResponseItf` |

The status is made for a quick display: `ok` (boolean) and `state`, the worst of the job types having an aggregator:

| State | Meaning |
|---|---|
| `ok` | All the job types are on time (delay below `data.aggr.late.tolerance.minutes`) and their last job succeeded |
| `late` | A job type is behind its expected position by more than the tolerance (catching up or blocked) |
| `failing` | The last job of a job type failed (retried after the delay) |
| `idle` | No aggregator registered (`ok` is true) |
| `disabled` | Aggregations disabled or target not available |

Per job type: `state` (also `waiting`: aggregator registered, no position yet), `positionMs`, `expectedMs`, `lagMs`,
`lagPeriods` (periods to aggregate), `running`, `pending` (recalculations waiting), `lastStatus`, `lastError`, `lastSuccessMs`, `lastFailureMs`,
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

The long term storage of the aggregated values is the **archive in files** below: MongoDB is the buffer of the recent
months, the jobs always work on MongoDB.

### Archive of the aggregated data in files

`DataAggregationArchiveService` and `DataFileStore`. MongoDB keeps the aggregated values of the recent months only:
each complete month is exported in files then **removed from MongoDB**.

**Organization**: one file per **device**, **aggregation method**, **period** and **month** (aggregation time):

```
{data.aggr.file.root}/aggr/{h1}/{h2}/{deviceId}/{method}/{hour|day}/{yyyy}/{yyyy-mm}.jsonl.gz
/data/aggr/3f/a2/6b2c1f0e8a1d4c3b2a190807/calc/hour/2026/2026-11.jsonl.gz
/data/aggr/3f/a2/6b2c1f0e8a1d4c3b2a190807/calc/day/2026/2026-11.jsonl.gz
```

- `data.aggr.file.root` (`/data/`): data directory of the installation, like `/files/` for the files module (the
  container mounts `./data` on `/data`). A local disk or a local mount (NFS). When it is not writable the export is
  disabled (warning at start), the aggregated data stay in MongoDB.
- `h1` / `h2`: two first bytes of the SHA-256 of the device id (256 × 256 directories): the device ids start with
  their creation time, the hash spreads them. Each directory stays small: devices per leaf, ≤ 7 methods per device,
  2 periods, one directory per year, 12 files per year.
- `method`: the collection without `data_raw_` (`calc`, `counter`, `first_last`, `count`, `count_distinct`,
  `compact`). A device has a method directory only when it has values of this method.
- Device ids other than `[A-Za-z0-9_-]{1,64}` are refused (`data-aggr-file-device-invalid`, no path injection).
- **Content**: gzip of JSON lines (MongoDB extended JSON: long, double, dates and arrays keep their type), one
  aggregated value per line `{ time, name, <results> }` sorted by time then name: the same results as the MongoDB
  documents. Encrypted values stay encrypted.
- **Reading a device over a period**: the path is computed (no index): the files of the months covered are read
  (`DataFileStore.read(deviceId, collection, period, from, to, consumer)`), the recent months come from MongoDB.

**Export of a month** (by the instance handling both job types of the collection, when none of its jobs run and no
recalculation waits; its jobs wait during the export):

1. The month is complete: its hours **and the first hour of the next month** (start value of the sequential
   aggregations) are aggregated, its days too, plus `data.aggr.file.export.delay.days` (2) days aggregated after the
   month (recent recalculations stay in MongoDB). The oldest month with values in MongoDB is exported first.
2. Hourly then daily values streamed from MongoDB sorted by device: one file per device, written in a temporary
   file of the same directory, synced, then renamed (a visible file is always complete).
3. Export recorded in `data_aggr_exports` (`{ collection, month, exportedAt, devices, values }`), then the month
   removed from MongoDB. After a failure the export is done again from the start (files replaced).

**Replay or recalculation of an exported month**: before a job runs on a period of an exported month, the month is
**loaded back in MongoDB** from its files (hours and days), the files and the export record are removed; the job then
runs as usual and the month is exported again once complete. The aggregations never read the files, a file is never
stale. A reload is done again from the start after a failure (the month is first removed from MongoDB). Cost: the
devices having a file for the month are found by walking the directories (rare operation).

**Query**: the data query API (`GET /data/1.0/device/{id}/values`, `DataAggregatedQueryService`) reads the hourly /
daily aggregates of a device from the files of the archived months and from MongoDB, and computes the periods not yet
aggregated on the fly, see [Data query](README.md#data-query).

**Retention**: once a day the files of the months older than `data.aggr.file.retention.hour.years` /
`.day.years` (10 years, set in `itc/.env` by `ITC_DATA_AGGR_FILE_RETENTION_HOUR_YEARS` /
`ITC_DATA_AGGR_FILE_RETENTION_DAY_YEARS`) are removed with their empty directories and their export records; the temporary files left by
a stopped write are removed after one day.

**Metrics**: `data_aggr_file_exports_total` (months exported), `data_aggr_file_reloads_total` (months loaded back),
`data_aggr_file_lines_total` (values written). Logs: `Aggregated <collection> of <month> exported in files: <devices>
devices, <values> values in <ms> ms`, `... loaded back from the files ...`.

### Counter aggregation (collection `data_raw_counter`)

Family fields with the aggregation `counter`: a counter that only grows (pulses, people, energy index...) but can be
reset (device restart, battery change, overflow, manual reset) to 0 or to a lower value, then grows again. Aggregator
`DataCounterAggregator` (`com.disk91.data.aggregators`), not parallelizable (an hour needs the previous one).

**Hourly** (from the non aggregated values):

- The values of the local hour are read (`aggregationTime` in the hour, real time window for the buckets), sorted by
  device, field and real time: the counters are processed one after the other, only one counter in memory.
- For each counter, from the oldest value to the newest (`DataCounterAccumulator`): a value higher than or equal to the
  previous one adds the difference; a lower value is a **reset**, the counter restarted from 0: the value itself is
  added. The increase is then the sum, per segment between two resets, of its maximum minus its start.
- The start of the first segment is the last value of the counter **before the hour**: the `last` of its aggregate of
  the previous hour, otherwise its last non aggregated value within `data.aggr.counter.lookback.hours` (168) before the
  hour (counter with values every few hours). Without previous value (first data of the counter, or beyond the
  lookback), the first value of the hour is the start: what the counter counted before its first data is unknown and
  not counted (otherwise a counter at 12000 when the aggregation starts would count 12000 in one hour).
- Example: last value of the previous hour 105, values 110, 120, 3, 10: (120 - 105) + (10 - 0) = 25, one reset.
- A counter without value in the hour has no aggregate for this hour (no 0 stored).

**Daily** (from the 24 hourly aggregates of the local day, all aggregated when the day job runs): sum of the
increases, counts and resets; `last` is the `last` of the latest hour. The day is never computed as "last value -
first value of the day": its first hour already starts from the last value of the previous day, so the increase
between the last value of the previous day and the first value of the day belongs to the day, and a counter that does
not start at 0 is never subtracted twice nor counted from 0.

**Start of the aggregations**: a counter has values before the first aggregated hour (the raw values are stored as
soon as the frames arrive, the first hour is aggregated 48 hours later): the start of its first hour is its last raw
value before it (lookback window), not 0 and not its first value of the hour. Only a counter without any value before
(new device, new field) starts from its first value.

**Aggregated document** (`data_hour_counter`, `data_day_counter`):

| Field | Content |
|---|---|
| `time` | Start of the period (aggregation time: local hour / local day of the device) |
| `meta` | `{ deviceId, name }` |
| `increase` | Increase of the counter over the period (long when all the values are integers, double otherwise) |
| `last` | Value of the counter at the end of the period (start of the next period) |
| `lastTime` | Real time of the last value |
| `count` | Number of values aggregated |
| `resets` | Number of resets detected |
| `encrypted` | `true` when the field is encrypted: `increase` and `last` are then encrypted with the device key |

An encrypted field (`encrypted` in the family) is decrypted with the device key during the aggregation and its
results are encrypted again: an aggregate never reveals a value stored encrypted. A device removed (or without key)
has its encrypted counters skipped with a warning.

### Common processing of the value aggregators

`DataCalcAggregator`, `DataFirstLastAggregator`, `DataCountAggregator` and `DataCountDistinctAggregator`
(`com.disk91.data.aggregators`, base `DataAbstractAggregator`, also used by the counter and the compaction) work the
same way, one collection at a time:

- **Hourly**: the raw values of the local hour (`aggregationTime` in the period, `time` in the raw window) are read
  once, in no particular order (no sort), into **one accumulator per device field kept in memory** (about 200 bytes
  each: 100 000 device fields ≈ 20 MB). The results are written **at the end**, once the period is fully read, by
  batches of 5000 values. The stop request is checked every 1000 values read and for each result written.
- **Daily**: from the hourly aggregates of the local day (exact results, see each aggregator).
- A raw value does not carry the aggregation of its field (`sum`, `avg`...): the **same results are computed for all
  the fields** of the collection, the read selects the one of the field aggregation. The history stays usable when the
  aggregation of a field changes within the collection.
- **Types**: integer values give integer results (long), decimal values give decimal results (double), even without
  decimal part (a `30.0` stays a double); the average is always a double.
- **Encryption**: as for the counters, the encrypted values are decrypted with the device key (cached for the job)
  and the numeric results encrypted again (`encrypted: true`); a device removed or without key has its encrypted
  fields skipped (calc) or without increase (first / last) with a warning.

### Statistics aggregation (collection `data_raw_calc`)

Family fields with the aggregation `sum`, `avg_min_max`, `min` or `max`. `DataCalcAggregator`, **parallelizable** (a
period does not depend on the previous one). Values that are not numbers are ignored (warning with their number).

Daily: merge of the hourly statistics: sum of the sums, min of the min, max of the max, sum of the counts, average =
sum / count (the exact average of the day, not the average of the hourly averages).

**Aggregated document** (`data_hour_calc`, `data_day_calc`):

| Field | Content |
|---|---|
| `time`, `meta` | Start of the period (aggregation time), `{ deviceId, name }` |
| `count` | Number of values (clear, even for an encrypted field) |
| `sum` | Sum of the values (field aggregation `sum`) |
| `min` | Lowest value (`min`, `avg_min_max`) |
| `max` | Highest value (`max`, `avg_min_max`) |
| `avg` | Average, double, 16 significant digits (`avg_min_max`) |
| `encrypted` | `true` when the field is encrypted: `sum`, `min`, `max`, `avg` are encrypted with the device key |

### First / last values aggregation (collection `data_raw_first_last`)

Family fields with the aggregation `first`, `last` or `increase`. `DataFirstLastAggregator`, **not parallelizable**
(the increase of an hour needs the last value of the previous one).

- `first` / `last`: by **real time** of the values, whatever their storage order (equal times: the first value read
  stays first, the last read becomes last). Any type, arrays included; kept **as stored** (an encrypted value stays
  encrypted, never decrypted for first / last).
- `increase`, only for the numeric values (a clear text such as `"0042"` is never a number): last value of the period
  minus the **last value before the period**: `last` of the previous hourly aggregate, otherwise the last raw value
  within `data.aggr.counter.lookback.hours` before the hour, otherwise the first value of the hour (first data of the
  field, what happened before is unknown). A consumption between a value at 9:50 and a value at 10:10 belongs to the
  10:00 hour, and the increases of the hours add up to the increase of the day. Signed: a lower value gives a negative
  increase (a meter that can restart must use `counter`).
- Daily: `first` of the earliest hour, `last` of the latest hour, sum of the counts and of the hourly increases.

**Aggregated document** (`data_hour_first_last`, `data_day_first_last`):

| Field | Content |
|---|---|
| `time`, `meta` | Start of the period (aggregation time), `{ deviceId, name }` |
| `first`, `firstTime` | First value of the period, as stored, and its real time |
| `last`, `lastTime` | Last value of the period, as stored, and its real time |
| `count` | Number of values |
| `increase` | Numeric fields only: increase over the period (encrypted for an encrypted field, absent without device key) |
| `encrypted` | `true` when the field is encrypted: `first` and `last` are the stored encrypted values, `increase` is encrypted |

### Count aggregation (collection `data_raw_count`)

Family fields with the aggregation `count` (button presses, events...). `DataCountAggregator`, **parallelizable**.
The values are only counted, never decrypted (an encrypted field gives a clear count). Daily: sum of the hourly
counts.

**Aggregated document** (`data_hour_count`, `data_day_count`):

| Field | Content |
|---|---|
| `time`, `meta` | Start of the period (aggregation time), `{ deviceId, name }` |
| `count` | Number of values of the period |
| `firstTime`, `lastTime` | Real times of the first and last values |

### Distinct count aggregation (collection `data_raw_count_distinct`)

Family fields with the aggregation `count_distinct` (different badges, devices seen...).
`DataCountDistinctAggregator`, **parallelizable**.

- The distinct values of a day **can't be computed from the hours** (a value seen in two hours would be counted
  twice): the hours **and the days** are aggregated from the raw values of their local period (the day job reads the
  raw values of the 24 hours, still available ~49 hours after the end of the day).
- The values are compared in their clear form (an encrypted value is decrypted with the device key) and kept in
  memory as **64 bits hashes** (same memory for any text length, never stored): at most
  `data.aggr.distinct.max.values` (10000) per device field and period. Beyond it the next distinct values are no
  longer counted: the result is a lower bound flagged `capped` (warning in the logs).
- **Raw values no longer complete** (retention, replay of an old day): a device field with less raw values in the day
  than the sum of its hourly `count` gets the highest of its hourly distinct counts when larger (lower bound) and the
  hourly count, flagged `partial`. A recalculation of an expired range is refused anyway (`data-aggr-raw-expired`).

**Aggregated document** (`data_hour_count_distinct`, `data_day_count_distinct`):

| Field | Content |
|---|---|
| `time`, `meta` | Start of the period (aggregation time), `{ deviceId, name }` |
| `distinct` | Number of distinct values of the period |
| `count` | Number of values of the period |
| `capped` | Present (`true`) when the limit of distinct values was reached: `distinct` is a lower bound |
| `partial` | Day only, present (`true`) when the raw values of the day were no longer complete: `distinct` is a lower bound |

### Compaction (collection `data_raw_compact`)

Family fields with the aggregation `compact`: values that can't be aggregated but are worth keeping (states, modes,
texts, booleans, arrays, positions), so their detail can be removed sooner. `none` stays the explicit choice of a
value not worth keeping. `DataCompactAggregator`, **parallelizable**.

- Hours **and days** are compacted **from the raw values** of their local period (segments and tracks of a day can't
  be rebuilt from the hours without loss). The raw values are streamed sorted by device, field and time: the values of
  **one device** are kept in memory, processed when the next device starts, then released.
- **Values** (`DataCompactValues`): only the changes are kept, as **segments** of the same value with the real times
  of the first and last values seen and their number. A segment does not span the silences of the device: it is cut
  when no value is received for `data.aggr.compact.silence.minutes` (120). The segment covers the values seen, the
  reader decides whether to extend it until the next one. At most `data.aggr.compact.max.segments.hour` (60) /
  `.day` (96) segments; beyond it (value changing too often) the period is cut into the same number of **fixed slots**
  of aggregation time (1 minute per hour, 15 minutes per day), each with its dominant value (held the longest: a value
  is held from its time to the next value, the silence delay or the end of the period), its number of changes and of
  distinct values. The size stays bounded, the changes over time stay visible. Compacting a value that changes at
  every frame can take more space than its raw values: accepted, the size stays bounded.
- **Positions** (`DataCompactPosition`): the `latitude` / `longitude` unit fields of the family in `compact` (non
  array) are processed together, with the `accuracy_meter` field in `compact` when present (values of the same frame
  joined on their real time). One latitude and one longitude are paired whatever their names; several pairs are
  matched by name once the words latitude / longitude / lat / lon / lng / long / accuracy / acc are removed (`gps_lat`
  + `gps_lon` + `gps_accuracy`). A latitude without its longitude in the family is compacted as a value. Positions out
  of range or at (0, 0) (no fix) are ignored. The summary is stored **under the name of the latitude field**, the
  longitude and accuracy fields have no aggregate of their own.
  - **Movement threshold**: max(`data.aggr.compact.still.radius.m` (50), 2 × accuracy of the two positions): GPS
    noise and imprecise positions (network, Wi-Fi with an accuracy of hundreds of meters) are not counted as moves.
  - `distance`: sum of the moves above the threshold. `still`: `radius95` within max(50 m, 2 × median accuracy).
  - `track`: the positions where the device moved, simplified (Douglas-Peucker, aligned points removed) to at most
    `data.aggr.compact.track.points.hour` (30) / `.day` (100) points, first and last kept.
- **Encryption**: the values of an encrypted field are decrypted to be compared and kept **as stored** (encrypted) in
  the segments and slots; the summary of an encrypted position is stored as **one encrypted JSON string**.
  `encrypted: true` for both. A device removed or without key has its encrypted fields skipped with a warning.
- The positions are found with the family **at the time of the aggregation**: a family changed later does not change
  the periods already compacted (replay to apply it).

**Aggregated document of a value** (`data_hour_compact`, `data_day_compact`, `kind: "values"`):

| Field | Content |
|---|---|
| `time`, `meta` | Start of the period (aggregation time), `{ deviceId, name }` |
| `kind` | `values` |
| `count` | Number of values of the period |
| `mode` | `changes` (segments) or `slots` (value changing too often) |
| `segments` | `changes`: `[{ v, from, to, n }]` value as stored, real times of its first / last value, number of values |
| `slots`, `slotMs` | `slots`: `[{ t, v, c, d }]` slot start (aggregation time), dominant value, changes, distinct values; slot duration |
| `last`, `lastTime` | Last value of the period, as stored, and its real time |
| `encrypted` | `true` when the field is encrypted: `v` and `last` are the stored encrypted values |

**Aggregated document of a position** (`kind: "position"`, `meta.name` = latitude field):

| Field | Content |
|---|---|
| `kind` | `position` |
| `lonName`, `accName` | Longitude field, accuracy field (absent when none) |
| `count` | Number of valid positions |
| `position` | `{ count, first: { t, lat, lon }, last, center: { lat, lon }, bbox: { minLat, minLon, maxLat, maxLon }, radius, radius95, distance, still, track: [[timeMs, lat, lon], ...] }` (meters); for an encrypted position, this document as one encrypted JSON string |
| `encrypted` | `true` when one of the position fields is encrypted |

### Writing an aggregator

```java
// Extend DataAbstractAggregator for the common tools (streamHour, findLastBefore, keyedDevice, decimal, protect,
// store by batch), see DataCalcAggregator for a complete example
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
| `data.aggr.ready.min.age.hours` | 48 | Minimum age of a period after its end before its aggregation |
| `data.aggr.counter.lookback.hours` | 168 | Counter and `increase`: search window of the last value before the hour when the previous hour has none |
| `data.aggr.distinct.max.values` | 10000 | Count distinct: distinct values kept per device field and period, beyond it a lower bound flagged `capped` |
| `data.aggr.compact.silence.minutes` | 120 | Compact: a segment of the same value is cut after this silence of the device |
| `data.aggr.compact.max.segments.hour` / `.day` | 60 / 96 | Compact: most segments per hour / day, beyond it the same number of fixed slots |
| `data.aggr.compact.track.points.hour` / `.day` | 30 / 100 | Compact: most points of a position track per hour / day |
| `data.aggr.compact.still.radius.m` | 50 | Compact: still radius and minimum movement threshold (meters), the threshold is max(radius, 2 × accuracy) |
| `data.aggr.file.enabled` | true | Export the complete months in files (false: the aggregated data stay in MongoDB) |
| `data.aggr.file.root` | /data/ | Data directory, the files are in `aggr/` |
| `data.aggr.file.export.delay.days` | 2 | Days aggregated after a month before its export |
| `data.aggr.file.retention.hour.years` / `.day.years` | 10 / 10 | Retention of the files |
| `data.aggr.recalc.max.days` | 31 | Longest range of a recalculation request |
| `data.aggr.initial.days.back` | 0 | First start: days aggregated before the last period ready |
| `data.aggr.late.tolerance.minutes` | 60 | Delay behind the expected position before `late` |
| `data.aggr.retry.minutes` | 15 | Delay before retrying a failed period |
| `data.aggr.lock.lease.s` | 300 | Lease of the lock of a job type |
| `data.aggr.history.days` | 30 | Retention of the job history |
| `data.aggr.audit.success` | true | Audit each successful job (failures always audited) |
| `data.aggr.hour.bucket.span.hours` | 168 | Bucket span of the hourly collections, at creation |
| `data.aggr.day.bucket.span.hours` | 8760 | Bucket span of the daily collections, at creation |

### Not yet implemented

- The call of `DataStoreService.delete(deviceId)` (all the data of a device: raw, aggregated, files) when a device is
  deleted: no device deletion event yet.
- S3 storage of the files.
- A retention per collection of the non aggregated data (`data.raw.retention.days` applies to all of them): remove the
  detail of `data_raw_compact` and `data_raw_none` sooner than the others.
