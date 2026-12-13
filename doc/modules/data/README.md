# Device Data storage / aggregation and management

This module stores the data received from the devices, decoded according to the data structure of their device family, 
and computes the aggregates (hourly, daily...) of these data.

A data point is a single piece of information. For example, a temperature is a data point. A sensor can return multiple 
data points, such as temperature and humidity. In that case, these are two distinct data points attached to the same 
reception ID, so they can be reconstructed if needed. They can also be processed completely independently.

Data is stored in appropriate tables at its most detailed level and is regularly aggregated (hourly, daily). The
aggregates of the recent months are kept in the database, the complete months are then archived in files, one per
device, aggregation method, period and month. Since aggregated data does not need to be modified afterward, queries
are generally historical or involve aggregations across devices, which are themselves relatively simple.

The size of the non-aggregated data stored in the database can represent significant volumes, since each data point from
each device creates an entry in this table. As a result, this storage can become very large. We therefore choose to store
it in a MongoDB structure, where the data can be sharded based on the device ID, for example, in order to distribute 
parallel processing across multiple storage nodes.

This data must be indexed on several dimensions. It may be queried by device, but also by the description or definition 
of the data itself. The general objective is, for example, to retrieve historical temperature data for a device in order 
to build a chart.

## Statistical data

Statistics tables analyze raw data independently of the device type, namely the pivot data and the metadata of the pivot 
device. They maintain information about device activity, such as calculating the number of received frames, the number 
of lost frames, and the average reception levels on an hourly or daily basis.

The goal is to produce generic information that can be displayed in the frontend and used to assess whether connected 
devices are operating correctly.

This data follows the aggregation principle, but in a way that is specific to this type of data.

## Storage

Data is stored in collections with similar aggregation behaviors, so aggregation processes can be run across the entire 
collection without having to account for the actual nature of the data stored there. Aggregation is a parameter of the 
received data and can therefore be used to route data storage to the appropriate location.

- `none` (`data_raw_none`) No aggregation is required for this data. It will therefore be stored only in the table, without post-processing,
  for a duration determined by configuration.

- `calculation` (`data_raw_calc`) Data types aggregated as `SUM`, `AVERAGE`, `minimum`, or `maximum` are grouped under the same size and 
  all use the same type of processing. Depending on the case, part of the data may be ignored during restitution. 
  However, to simplify the calculations, the same processing can be applied to all of them, and they will be processed accordingly.

- `count` (`data_raw_count`) The data is only counted. Therefore, what will be stored in the history is the number of occurrences of the data during this period.

- `count_distinct` (`data_raw_count_distinct`) The data is counted, but only unique values are considered. Therefore, what will be stored in the history is 
   the number of unique occurrences of the data during this period. Here, aggregation over the daily period cannot be performed from the hourly aggregation.

- `first_last` (`data_raw_first_last`, aggregations `first`, `last`, `increase`) The data will be aggregated by keeping either the first or the last value in the series. Depending on the
   case, either the first or the last value will be used. Here, however, both boundaries will be stored so that both cases 
   can be handled within the same collection. This collection is also used to calculate the ingress for the aggregations performed using this approach.

- `counter` (`data_raw_counter`) A specific category of `increase` where the value can return to 0, or at least decrease before rising again. 
  In this case, we sum all possible increases that occurred over the period. Processing the entire dataset is required to perform this operation.

- `compact` (`data_raw_compact`) Values that can't be aggregated (states, modes, texts, booleans, arrays) but are worth keeping: only the changes
  are kept, as periods of the same value (first and last time seen, number of values), with a maximum number of periods
  per hour / day (beyond it, fixed slots with the dominant value). The latitude / longitude fields in `compact` are kept
  together as a position: area (center, bounding box, radius), distance, still flag and a simplified track. Movement
  threshold: max(50 m, 2 × accuracy) when the frame has an `accuracy_meter` value. The detail can then be removed sooner.
  `none` stays the explicit choice of a value not worth keeping: never aggregated, removed after the retention.

The aggregated data (hourly, daily) is first stored in the database, which acts as a buffer for the recent months. Each
complete month is then archived in files and removed from the database. The files are classified by device, which is
generally the search key, then by aggregation method, period (hour / day) and month: a search of a device over a period
loads the few files of the months covered, without index nor heavy processing. The files are stored on a local disk
(or a local mount) and kept 10 years by default. See [Implementation / Aggregated data storage](#aggregated-data-storage).


## Data Query

There is a strong intent for the frontend to be vibe-coded with minimal changes to the backend. Backend changes should 
mainly focus on implementing specific processes.

The frontend display should be as generic as possible, enabling easy customization with an LLM without having to create 
dedicated APIs. Since I am not a fan of GraphQL, I would not choose that type of approach. However, because we are dealing 
with time series, the queries that are actually performed regularly are historical queries organized by date, associating 
one or more data points with a specific device.

This is therefore the query model that will be used, with automatic aggregation based on the amount of data being requested.

The objective is to return a reasonable amount of data to the frontend so that processing times remain appropriate and 
realistic, even though the overall data volumes can become significant.

## Aggregation mechanism

Aggregations are run every hour to process the data. They should preferably process all data that is more than two hours old, 
to ensure that all data has been fully received.

This delay must be configurable. During the intermediate period, non-aggregated data is aggregated on the fly before being 
transmitted when needed.

Aggregation is handled through jobs. Since there are different types of aggregations, different jobs are launched for each 
aggregation type. The system must make it possible to determine whether these jobs should run in parallel or sequentially, 
with a number of workers defined by the configuration.

It may also be possible to parallelize processing based, for example, on the target device in order to split the workload. 
However, this is an option to be considered later. For now, processing will generally be sequential: data is loaded into memory, 
aggregations are computed in memory, and the result is then flushed to the storage system.

Aggregation processing may consume a significant amount of memory, especially if the number of devices and the size of the 
data become large, particularly for newly generated data within the hourly period. In that case, splitting the processing will be useful.

The framework running the aggregation jobs (schedule, positions, catch up, replay, parallelism, metrics, audit,
supervision APIs) is described in [Aggregation framework](aggregation.md).
Supervision front-end (god admin): skill [skills/skill_data_aggregation](skills/skill_data_aggregation/SKILL.md).

The job must always aim to aggregate data over a one-hour period, then over a one-day period, generally relying on the one-hour data. 
If the system falls behind in its aggregations, it must still process the data hour by hour so that memory consumption remains 
controlled and globally stable for a constant data volume.

The solution produces statistics and monitoring data through the audit log of these batch executions, ensuring that the 
system is not falling behind and remains controllable. The metrics are much more precise and must be sent progressively to 
Prometheus so that dashboards can be built in Grafana. The key monitoring indicators are the number of processed items, the 
total database volumes, the average response time for data queries, the execution times of the batches, and the total processing 
durations of hourly and daily batches.

These indicators make it possible to verify that the system is able to process data continuously.

## Aggregation time and device timezone

### Why

Aggregates are computed over periods of the **local time of the device**: a daily aggregate of a device installed in 
Paris covers its day from midnight to midnight in Paris, not in UTC. At the same time, the searches must be simple and
identical for every device, whatever its timezone: "the data of 2026-07-01" must be a single UTC range,
`[2026-07-01T00:00Z, 2026-07-02T00:00Z[`, for all the devices.

### Principle

Each stored data carries two dates (stored as `time` and `aggregationTime` in the time series collections, see
Implementation / Storage):

| Date | Content | Usage |
|---|---|---|
| `timeMs` (real time) | the real UTC instant of the data | display, ordering, history, real time computations |
| `aggregationTimeMs` | the **local date and time of the device at this instant, written as if it was UTC** | aggregations and period searches |

`aggregationTimeMs = timeMs + offset(device timezone, timeMs)`; the offset includes the daylight saving time of the
date of the data.

With this value, every period (hour, day, week, month) is searched with UTC boundaries and returns the local period of
each device: the day `[00:00Z, 24:00Z[` on `aggregationTimeMs` is the local day from midnight to midnight of every
device.

### Example

Device in `Europe/Paris`, summer time (UTC+2):

| Real time (UTC) | Local time (Paris) | aggregationTimeMs | Daily aggregate |
|---|---|---|---|
| 2026-06-30 21:59 | 2026-06-30 23:59 | 2026-06-30 23:59 | June 30th |
| 2026-06-30 22:00 | 2026-07-01 00:00 | 2026-07-01 00:00 | July 1st |
| 2026-07-01 00:00 | 2026-07-01 02:00 | 2026-07-01 02:00 | July 1st |
| 2026-07-01 21:59 | 2026-07-01 23:59 | 2026-07-01 23:59 | July 1st |
| 2026-07-01 22:00 | 2026-07-02 00:00 | 2026-07-02 00:00 | July 2nd |

The search of July 1st, `aggregationTimeMs` in `[2026-07-01T00:00Z, 2026-07-02T00:00Z[`, returns for this device the
data received between 22:00 UTC on June 30th and 22:00 UTC on July 1st, which is its local day; for a device in UTC,
the same search returns the data of the UTC day.

### Where the timezone comes from

- The timezone is defined in the **device family** (`timezone`, IANA id like `Europe/Paris`, default `UTC`) and
  **copied into the device when it is created** with this family (`Device.applyFamily`). It can be changed afterward on
  the device only.
- The device carries it (`Device.timezone`, `UTC` when not set for the devices created before this feature).
- When a data is received, the real UTC time is stored with the aggregation time computed by
  `Device.getAggregationTimeMs(timeMs)` (static version `Device.toAggregationTimeMs(timeMs, timezone)`).
- Fixed offsets (`+02:00`) are refused: they do not follow the daylight saving time.

### Daylight saving time

- In spring, the local hour skipped (02:00 to 03:00 in Paris) has no data: its hourly aggregate is empty and the local
  day lasts 23 hours.
- In autumn, the local hour repeated (02:00 to 03:00 in Paris) receives the data of 2 real hours: its hourly aggregate
  covers 2 hours and the local day lasts 25 hours.
- Aggregations based on a duration (rates, averages per hour) must take the real duration of the period into account
  (`timeMs` of the first and last data), not the length deduced from `aggregationTimeMs`.

### Timezone change

Changing the timezone of a device only applies to the data received afterward: the aggregation time already stored is
not recomputed. The local day of the change can then be shorter or longer than 24 hours.

## Implementation

### Decoded data processor

`DataDecodedProcessor` is the first processor of the pivot processing chain of the capture module
(`DefaultProcessorForPivot`): it is registered with the id `0` by the `Data` module class at startup
(`DefaultProcessorForPivot.addProcessor("0", ...)`, removed at shutdown). The processors are called in the ascending
order of their id: other processors can be added after it (`1`, `2`...), or replace it by registering the id `0`.

For each pivot:

1. Only the frames received successfully are processed: network status `NWK_STATUS_SUCCESS`, capture status other
   than `CAP_STATUS_FAILURE` / `CAP_STATUS_REJECTED`, a device id (`metadata.deviceId`) and a decoded payload.
2. The decoded payload is read: `$` + encrypted text (capture key) or base64 text, a plain JSON text is also accepted.
   It must be a JSON object, at most `data.decoded.max.size` characters.
3. The pivot is linked to its **device** (device cache) and to the **device family** of the device (family cache).
   Nothing is done when the device has no family, the family has no data structure or its decoder is not `object`.
4. Each field of the family data structure (`dataStruct`) is searched by its name at the first level of the decoded
   object (the structure is flat, the decoder flattens the data). The other keys of the object are ignored.
   - A missing value (absent or `null`) is skipped; a **mandatory** field missing rejects the whole frame (nothing is
     stored).
   - The value is converted into the field type (`DataValueConverter`), tolerant conversions: a number given as a
     string, a double without decimal part for an integer, `0` / `1` / `"true"` / `"false"` for a boolean, a scalar
     for an array (array of one value), any value for a string (an object or array is kept as its JSON text). Strings
     longer than `data.string.max.length` are truncated; arrays larger than `data.array.max.size`, `NaN` / infinite
     values and values not matching the type are invalid. An invalid optional value is skipped, an invalid mandatory
     value rejects the frame.
   - An **encrypted** field is stored encrypted with the device key (`Device.encrypt`, array value by value), never in
     clear: when the device has no key yet (devices created before the encryption support) the key is created and
     saved only if the device still has none in the database (concurrent frames, several instances), then read again.
     A value that can't be encrypted is skipped.
5. The data points are stored through the data store (`DataStoreService`, see below): aggregation time, encryption and
   collection routing.

The **time** of the data is the network time of the frame (`metadata.nwkTimestamp`), closest to the measure; the
platform reception time (`rxTimestampMs`) is used when the network time is unknown or more than
`data.time.future.tolerance.ms` after the reception. The aggregation time is computed with the device timezone (see
above).

The device characteristics (battery, position of the fields flagged `isDeviceCharacteristic`) are not updated by this
processor yet.

### Data store

`DataStoreService` (`com.disk91.data.services`) is the single entry point to store data points of a device: the
decoded data processor uses it, and so can any custom service storing data coming from another source or computed
from other data. It also reads the values of a field of a device (latest, last n, period) for the custom services,
and the data query API reads through it. `delete(deviceId)` removes all the data of a device (non aggregated,
aggregated in MongoDB and files). The points are described with `DataStorePoint` (`com.disk91.data.interfaces`). Usage, rules and
errors: [Custom service data storage](custom-service-data-storage.md), skill [skill_custom_data_storage](skills/skill_custom_data_storage/SKILL.md).

### Storage

The non aggregated data points are stored in MongoDB **time series collections**, one collection per aggregation
process (`DataCollection`), the collection being given by the aggregation of the family field when the value is
received:

| Collection | Aggregations |
|---|---|
| `data_raw_none` | `none` (and unknown) |
| `data_raw_calc` | `sum`, `avg_min_max`, `min`, `max` |
| `data_raw_count` | `count` |
| `data_raw_count_distinct` | `count_distinct` |
| `data_raw_first_last` | `first`, `last`, `increase` |
| `data_raw_counter` | `counter` |
| `data_raw_compact` | `compact` |

Each value of each field is one measurement (`DataRawValue`): every data point stays individually readable, the values
of a frame are not grouped together.

```json
{
  "_id": "ObjectId",                     // added by the driver, identifies the data point
  "time": "Date",                        // time field: real UTC time of the value
  "meta": {                              // meta field: one series per device and field
    "deviceId": "string",
    "name": "string"                     // family field name
  },
  "aggregationTime": "Date",             // local time of the device written as UTC (aggregations)
  "value": "any"                         // native value: Long (integer), Double, Boolean, String, a list for an array
  // "encryptedValue": "string"          // instead of value for an encrypted field: base64 encrypted string, list of
                                         // encrypted strings for an array
}
```

What is not stored, because it is implicit:
- the type and the array flag of the field: given by the BSON type of the value and by the device family;
- the aggregation: given by the collection, and by the device family inside a collection (`calc` mixes sum / average /
  min / max);
- the encrypted flag: the value is in `encryptedValue` instead of `value`;
- the frame id (`rxUuid`): a random UUID does not compress, it would be the largest part of a data point; a value is
  identified by its device, field and time, the frame stays available in the capture module;
- the Java class (`_class`): the documents are written without the Spring mapping.

**How MongoDB stores them**: the measurements of one series (`meta`: one field of one device) are grouped in buckets
covering `data.raw.bucket.span.hours` (24h by default) and compressed by column: the meta and the field names are
stored once per bucket, the times as deltas, the values of a series share a type. The indexes reference the buckets,
not the values, they stay small enough to be kept in memory. The queries see one document per data point. Choosing
the span: a longer span compresses better (low frequency devices), a shorter span makes the aggregation of one hour
read less data (a bucket is decompressed as a whole). The span is applied when a collection is created and can only be
increased afterward (applied at startup).

**Two times**: the time field is the real UTC time, used by the queries (charts, history), the retention and the
bucket order. The aggregation time is a plain field: it is not monotonic (it goes back one hour when the daylight
saving time ends, it changes with the device timezone). An aggregation job looking for the local period `[A, B[`
filters `time` in `[A - 14h, B + 12h[` (the offset of a timezone is between -12h and +14h) and `aggregationTime` in
`[A, B[`: the time filter selects the buckets through the index, the aggregation time filter uses the min / max that
each bucket keeps for every field. The aggregated collections (hourly, daily) use the aggregation time (start of the
local period) as time field.

**Retention**: `data.raw.retention.days` is the `expireAfterSeconds` of the collections (0: kept forever), applied at
each startup: MongoDB removes a bucket once all its values are older than the retention.

The collections are created at startup when they do not exist. A collection with the same name that is not a time
series (first data model) is renamed `<name>_legacy_<time>`: its data is kept but no longer used.

The collections are **sharded** on `{ meta.deviceId: 1, meta.name: 1, time: 1 }` (range) when the MongoDB sharding is
enabled: the buckets of a series stay on the same shard, a device query is routed to one shard, the aggregation jobs
run on all the shards in parallel. Done once at startup (parameter `data.shard.init`, version 3, retried at the next
start on failure, a collection already sharded is accepted). Indexes:

| Index | Keys | Usage |
|---|---|---|
| `data_dev_name_time` | `meta.deviceId, meta.name, time` | values of fields of a device over a period (API), shard key |
| `meta_1_time_1` | `meta, time` | created by MongoDB with the collection |

### Aggregated data storage

The aggregation jobs ([Aggregation framework](aggregation.md)) write the hourly and daily results in two stages:

**1. MongoDB, buffer of the recent months**: time series collections `data_hour_<suffix>` / `data_day_<suffix>`, the
suffix of the raw collection (`data_hour_calc`, `data_day_counter`...), `data_raw_none` has none. One document per
field of a device and period:

```json
{
  "time": "Date",                        // start of the period, aggregation time (local time of the device as UTC)
  "meta": { "deviceId": "string", "name": "string" },
  // results of the aggregation method, e.g. calc: count, sum, min, max, avg; counter: increase, last...
  "encrypted": true                      // when the results of an encrypted field are encrypted
}
```

Same index and shard key as the raw collections (`meta.deviceId, meta.name, time`, parameter `data.aggr.shard.init`),
buckets of `data.aggr.hour.bucket.span.hours` (168) / `data.aggr.day.bucket.span.hours` (8760). The results of each
method are described in [Aggregation framework](aggregation.md).

**2. Files, archive of the complete months**: once a month is complete (its hours, the first hour of the next month and
its days aggregated, plus `data.aggr.file.export.delay.days` days), it is exported in files then removed from MongoDB:

```
{data.aggr.file.root}/aggr/{h1}/{h2}/{deviceId}/{method}/{hour|day}/{yyyy}/{yyyy-mm}.jsonl.gz
/data/aggr/3f/a2/6b2c1f0e8a1d4c3b2a190807/calc/hour/2026/2026-11.jsonl.gz
```

- `data.aggr.file.root` (`/data/`): data directory of the installation, like `/files/` for the files module (the
  container mounts `itc/data` on `/data`). Not writable: the export is disabled, the aggregated data stay in MongoDB.
- `h1` / `h2`: two first bytes of the SHA-256 of the device id, spreading the devices on 65536 directories (the device
  ids start with their creation time); `method`: the collection suffix (`calc`, `counter`, `first_last`, `count`,
  `count_distinct`, `compact`).
- Content: gzip of JSON lines (MongoDB extended JSON, types kept), one aggregated value per line
  `{ time, name, <results> }` sorted by time then name, the same results as in MongoDB, encrypted values stay
  encrypted. Written in a temporary file then renamed: a visible file is always complete.
- The exported months are recorded in `data_aggr_exports`. A replay or recalculation of an exported month loads it back
  in MongoDB first (its files are removed), it is exported again once complete: the jobs never read the files.
- Retention: `data.aggr.file.retention.hour.years` / `.day.years` (10 years), the older files are removed once a day.
- Reading (`DataFileStore.read(deviceId, collection, period, from, to, consumer)`): the path is computed from the
  device, the method and the months covered.

Details: [Archive of the aggregated data in files](aggregation.md#archive-of-the-aggregated-data-in-files).

### Data query

`GET /data/1.0/device/{id}/values?names=temperature,humidity&from=<ms>&to=<ms>&grouped=false&resolution=auto`

- **Rights**: the requester needs the **device read** role on the device: global device read role, device read role
  on a group of the device, or owner of one of the groups of the device (decided by the users module through
  `DeviceManagementService.getReadableDevice`). `403 dev-device-forbidden` otherwise.
- `names`: comma separated field names, all the fields of the device family when empty (at most
  `data.query.max.fields`). An unknown name is refused (`data-query-field-unknown`): only the fields of the current
  family data structure can be read.
- `from` / `to`: period, both included, ms since epoch; default `to` = now, `from` = `to` - `data.query.default.hours`.
- **Resolution**: the caller does not know the aggregation of the fields, the resolution is chosen from the length of
  the period (`DataResolution.fromPeriod`): up to `data.query.raw.max.hours` (72h) the non aggregated values (`raw`),
  up to `data.query.hour.max.days` (31 days) the hourly aggregates (`hour`), the daily aggregates above (`day`).
  `resolution=hour` / `day` asks for a coarser resolution (a week in days); a finer one than the period allows is
  refused (`data-query-resolution-too-fine`), an unknown value too (`data-query-resolution-invalid`).
- Raw values: the 7 collections are read in parallel (the collection of a field depends on its aggregation, which may
  change over time) with the index `meta.deviceId, meta.name, time`, sorted by time; the encrypted values are decrypted with
  the device key.
- At most `data.query.max.values` values are returned (the oldest ones, all the fields together): `truncated: true` and
  HTTP `206` above.
- Every value comes with its timestamp. Numeric non array fields are flagged `display: "chart"` (points ready for a
  time chart); boolean, string and array fields `display: "list"` (timestamped values for a table or a timeline).
  Each field gives its `aggregation` (device family), the `resolution` of its values and `fromMs` when its values
  start after the beginning of the period.
- **Fields never aggregated** (`none`) in an hourly / daily response: their received values over the last
  `data.query.raw.max.hours` (72h) of the requested period, the longest period of the raw resolution, and nothing
  before (their older values are not summarized, and are removed by the retention): `resolution: "raw"`, `fromMs` =
  start of this window (absent when it covers the whole period). They count in the limit of values.
- `grouped=true`: the values are returned in `rows` sharing the same timestamp (`{ t, v: { name: value } }`), a field
  without value at a timestamp is absent from the row. The values of a frame (raw) or of a period (aggregated) share
  the same timestamp, useful for a multi-series chart or a table. The `points` of the fields are then empty.

**Aggregated resolutions** (`DataAggregatedQueryService`), per aggregation method (collection), in parallel:

1. The periods are the **local hours / days of the device** (aggregation time, see above): the requested period is
   converted to aggregation time, each point carries the **real UTC start** of its period (`t`); the response gives
   the device `timezone` to label the days.
2. **Stored aggregates**: the files of the archived months covered (a stat per month, no index), then MongoDB
   (`data_hour_*` / `data_day_*`, index `meta.deviceId, meta.name, time`); MongoDB wins when a month is in both (export
   in progress). The encrypted results are decrypted with the device key.
3. **Periods not yet aggregated** (after the position of the collection: the last ~48 hours by default, see
   [When a period is aggregated](aggregation.md#when-a-period-is-aggregated)): computed **on the fly** from the non
   aggregated values with the accumulators of the aggregators, the same rules (increase from the last value of the
   previous period, counter resets, compaction segments and tracks). The response gives `provisionalFromMs`: the
   values from this time may still change with late frames until their aggregation. The functional tests check that
   the on the fly computation gives exactly the stored aggregates for the 6 methods.
4. On the fly computation is limited to `data.query.live.max.hours` (168) before now: when the aggregation is late
   beyond, the older periods without aggregate are missing and the response is flagged `partial: true`.

Value of a point per field aggregation (`v`, with `n` the number of values of the period):

| Field aggregation | `v` | Other point fields |
|---|---|---|
| `avg_min_max` | average | `min`, `max`, `n` |
| `sum` / `min` / `max` | sum / lowest / highest value | `n` |
| `count` | number of values | |
| `count_distinct` | number of distinct values | `n`, `approx: true` when a lower bound (limit reached, raw values removed) |
| `first` / `last` | first / last value of the period (any type) | `n` |
| `increase` | increase over the period (from the last value of the previous period) | `n` |
| `counter` | increase over the period, resets included | `n` |
| `compact` value | one point per **segment** of the same value: `t` first value, `to` last value | `n`; slots (value changing too often): `t` slot start, `to` slot end, dominant value, `approx: true` |
| `compact` latitude / longitude | one point per position of the simplified **track** (`t` real time of the position) | |
| `compact` accuracy | `radius95` of the positions of the period (meters) | `n` |
| `none` | the **received values** of the last `data.query.raw.max.hours` (72h) of the period, nothing before: field `resolution: "raw"`, `fromMs` start of this window | raw points `{ t, v }` |

The numbers keep their type: integers for the integer sums / min / max / increases, double for the averages and
decimal values.

Response (`DataDeviceValuesResponseItf`):

```json
{
  "deviceId": "6b1af08b87c5ad6b63dcaff4",
  "fromMs": 1796300000000, "toMs": 1796904410000,
  "resolution": "hour",         // raw, hour, day
  "available": true,            // always true (compatibility)
  "truncated": false,           // true: limited to the oldest values (HTTP 206)
  "grouped": false,
  "timezone": "Europe/Paris",   // local hours / days of the aggregated resolutions
  "provisionalFromMs": 1796731200000, // aggregated: values computed on the fly from this time, null when none
  "partial": false,             // aggregated: periods missing (aggregation late beyond the on the fly window)
  "fields": [
    { "name": "temperature", "description": "Ambient temperature", "type": "double", "unit": "celsius",
      "isArray": false, "display": "chart", "aggregation": "avg_min_max", "resolution": "hour",
      "points": [ { "t": 1796302800000, "v": 21.2, "min": 20.5, "max": 22.0, "n": 4 } ] },
    { "name": "door", "type": "boolean", "unit": "none", "isArray": false, "display": "list",
      "aggregation": "compact", "resolution": "hour",
      "points": [ { "t": 1796302900000, "to": 1796304100000, "v": false, "n": 3 } ] },
    { "name": "label", "type": "string", "unit": "none", "isArray": false, "display": "list",
      "aggregation": "none", "resolution": "raw", "fromMs": 1796645210000,
      "points": [ { "t": 1796890000000, "v": "ok" } ] }
  ],
  "rows": []                    // grouped=true: [ { "t": 1796302800000, "v": { "temperature": 21.2 } } ]
}
```

Errors: `400` (`dev-device-invalid-id`, `data-query-period-invalid`, `data-query-field-invalid`,
`data-query-field-unknown`, `data-query-too-many-fields`, `data-query-resolution-invalid`,
`data-query-resolution-too-fine`), `403` (`dev-device-forbidden`), `404` (`dev-device-not-found`).

Front-end usage: skill [skills/skill_device_data](skills/skill_device_data/SKILL.md).

### Configuration (`data.properties`)

| Key | Default | Usage |
|---|---|---|
| `data.decoded.processor.enable` | true | Decoded data processor active |
| `data.decoded.max.size` | 65536 | Largest decoded payload processed (characters) |
| `data.string.max.length` | 1024 | Longest string value stored, truncated above |
| `data.array.max.size` | 256 | Largest array value stored, invalid above |
| `data.time.future.tolerance.ms` | 300000 | Network time accepted after the reception time |
| `data.raw.bucket.span.hours` | 24 | Time span of a bucket (1 to 8760), at creation, can only be increased |
| `data.raw.retention.days` | 0 | Retention of the non aggregated data, 0 kept forever |
| `data.store.read.max.values` | 100000 | Maximum number of values read by a custom service in one call |
| `data.query.raw.max.hours` | 72 | Longest period returned with the non aggregated data |
| `data.query.default.hours` | 24 | Period returned when no start is given |
| `data.query.hour.max.days` | 31 | Longest period returned with the hourly aggregates, the daily ones above |
| `data.query.live.max.hours` | 168 | Periods not yet aggregated computed on the fly up to this age, missing (partial) above |
| `data.query.max.values` | 20000 | Maximum number of values returned by a query |
| `data.query.max.fields` | 50 | Maximum number of fields of a query |

The `data.aggr.*` keys of the aggregation framework are listed in [Aggregation framework](aggregation.md#configuration-dataproperties).
