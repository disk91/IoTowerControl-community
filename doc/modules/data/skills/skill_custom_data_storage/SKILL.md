---
name: skill_custom_data_storage
description: A skill to write a backend custom service (Java 21 / Spring Boot) that stores data points of a device (data coming from another source, values computed from other data) and reads them back (latest value, last n values, values of a period) through the internal DataStoreService of the data module. Covers the data point description, the storage rules, the reading functions and their optimization, the integration in the pivot processor chain and the pitfalls. Based on IoT Tower Control backend.
license: GPL-3.0
metadata:
  author: "disk91"
  version: "1.1.0"
---

# Custom service data storage

## Overview

The data module stores the data of the devices in MongoDB time series collections: one measurement per value of a
field of a device, in the collection of the aggregation of the field. `DataStoreService` is the **only** way to
write and read this data from Java code: the decoded data processor (values extracted from the frames) and the data
query API use it, and so must any custom service.

Use this skill when a backend service must:
- store values that do not come from the decoded payload of a frame: another source (external API, file import,
  another platform) or computed values (dew point from temperature and humidity, consumption from an index, alarm
  counters...);
- read the stored values of a device: latest value, last n values, values of a period, to compute something or to
  take a decision.

Do not use it for the front-end: the front-end reads the data with the data query API (skill `skill_device_data`).

| Class | Package | Role |
|---|---|---|
| `DataStoreService` | `com.disk91.data.services` | store and read the values |
| `DataStorePoint` | `com.disk91.data.interfaces` | a value to store with its description |
| `DataStoreValue` | `com.disk91.data.interfaces` | a value read: name, time, aggregation time, clear value |

Reference documentation: `doc/modules/data/custom-service-data-storage.md`. Complete example service:
[assets/custom_service_example.md](assets/custom_service_example.md).

## What the service does for you

When storing, the caller only gives the device and the values with their description. The service:
1. validates all the points of the call; one invalid point rejects the whole call, nothing is stored;
2. converts each value into its type (tolerant: `"22.5"` for a double, `48.0` for an integer, `0` / `1` for a
   boolean, a single value for an array);
3. gives the storage time to a point without time;
4. computes the **aggregation time** from the device timezone;
5. encrypts the values flagged encrypted with the device key, and creates the key when the device has none;
6. inserts each value into the time series collection of its **aggregation** (`none`, `calc`, `count`,
   `count_distinct`, `first_last`, `counter`, `compact`).

When reading, the service searches the collections, decrypts the encrypted values, converts them into their type and
sorts them by time.

Never write to or read from the `data_raw_*` collections directly: their structure (time series, meta field, encrypted
values) is an internal detail of the data module.

## Getting the device (and the family)

```java
@Autowired protected DeviceCache deviceCache;
@Autowired protected DeviceFamilyCache deviceFamilyCache;
@Autowired protected DataStoreService dataStoreService;

Device device = deviceCache.getDevice(deviceId);                    // ITNotFoundException
DeviceFamily family = deviceFamilyCache.getFamily(device.getFamilyId()); // only when the family describes the values
```

`DataStoreService` uses the device id and timezone, and the device key for the encrypted values. It does **not check
any user right**: it is called by backend code. When your service is reached from an API on behalf of a user, check
the rights first with the devices module, for example
`deviceManagementService.getReadableDevice(requester, isGodAdmin, deviceId)` (device read), never by recomputing the
roles yourself.

## Storing

### Describe the values

A `DataStorePoint` is described either by your code or by a field of the device family:

```java
// Described by the caller: name, type, aggregation (null = NONE), value
DataStorePoint p1 = DataStorePoint.of("dewPoint", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, 12.4)
        .at(timeMs);                     // real UTC time in ms, omitted = now
DataStorePoint p2 = DataStorePoint.of("levels", DeviceFamilyFieldType.INTEGER, null, List.of(1, 2, 3)).asArray();
DataStorePoint p3 = DataStorePoint.of("secret", DeviceFamilyFieldType.STRING, null, "S3").encrypted();

// Described by a field of the device family: type, aggregation, array and encryption of the field
DataStorePoint p4 = DataStorePoint.fromField(familyField, value).at(timeMs);
```

| Property | Default | Rule |
|---|---|---|
| name | required | `[A-Za-z0-9_-]`, 1 to 64 characters, like the family field names |
| type | required | `STRING`, `INTEGER`, `DOUBLE`, `BOOLEAN` |
| aggregation | `NONE` | decides the collection and the future aggregations (hourly, daily) |
| `asArray()` | not an array | the value is a list (or a Java array) of values of the type |
| `encrypted()` | clear | stored encrypted with the device key, returned decrypted by the reads |
| `at(timeMs)` | now | at most `data.time.future.tolerance.ms` (5 min) in the future; any past time is accepted |

Choosing the aggregation: `AVG_MIN_MAX` for a measure (temperature, level), `SUM` for quantities to add up over a
period, `COUNT` / `COUNT_DISTINCT` for events, `LAST` / `FIRST` for states, `INCREASE` for an index that only grows,
`COUNTER` for a counter that may go back to 0, `COMPACT` for values that can't be aggregated but are worth keeping
(states, modes, texts, positions: only the changes are kept), `NONE` for values not worth keeping (never aggregated,
removed after the retention).

### Store

```java
// Several values of a device, one call (preferred: validated together, one insert per collection)
int stored = dataStoreService.store(device, List.of(p1, p2, p3));

// One value
dataStoreService.store(device, p4);

// Values described by the device family, by field name (null values ignored)
dataStoreService.storeFamilyValues(device, family, timeMs, Map.of("temperature", 21.5, "humidity", 48));
```

All the methods throw `ITParseException` when a point is invalid (see Errors). Group the values of a device at the
same time in one call; the inserts of a call are done per collection, they are not one transaction.

### Visible by the data query API or not

The data query API (front-end) only returns the **fields of the device family** data structure. A value stored with
a name that is not a field of the family is kept and readable with the read functions below, but the front-end
does not see it. When the values must be displayed, add the field to the device family (name, type, unit,
aggregation, description) and store with `DataStorePoint.fromField(...)` or `storeFamilyValues(...)`, so the
description always matches the family.

## Reading

```java
// Latest value of a field (ITNotFoundException data-store-value-not-found when there is none)
DataStoreValue last = dataStoreService.getLast(device, "temperature", DeviceFamilyFieldType.DOUBLE, null);
DataStoreValue lastT = dataStoreService.getLast(device, familyField);

// Last n values, most recent first; fewer than n when there are not enough
List<DataStoreValue> last10 = dataStoreService.getLastN(device, "temperature", DeviceFamilyFieldType.DOUBLE, null, 10);
List<DataStoreValue> last10f = dataStoreService.getLastN(device, familyField, 10);

// Values of a period, oldest first, both bounds included (ITOverQuotaException above data.store.read.max.values)
List<DataStoreValue> day = dataStoreService.getBetween(device, "temperature", DeviceFamilyFieldType.DOUBLE, null, fromMs, toMs);
List<DataStoreValue> dayF = dataStoreService.getBetween(device, familyField, fromMs, toMs);

// DataStoreValue
long t = last.getTimeMs();                 // real UTC time
long at = last.getAggregationTimeMs();     // local time of the device written as UTC
Object v = last.getValue();                // Long, Double, Boolean, String, List for an array
```

| Parameter | Rule |
|---|---|
| type | converts the decrypted values; `null` returns encrypted values as decrypted strings. Clear values keep their stored type: an integer is a `Long`, a double a `Double` |
| aggregation | `null`: the 7 collections are searched in parallel (a field may have changed of aggregation, its older values stay in the former collection). Given: only its collection, one query instead of seven. The `DevFamilyField` variants search all the collections |
| n | 1 to `data.store.read.max.values` (100 000) |
| fromMs / toMs | both included; above `data.store.read.max.values` values: `ITOverQuotaException`, read shorter periods |

**Performance**
- Latest values: `getLast` is `getLastN(..., 1)`. Both search a window close to now first (2 bucket spans, 2 days by
  default) and widen it (x8: 16 days, 128 days, 1024 days, then all the history) only when it holds less than n
  values. A search without time limit would read all the buckets of the field (its whole history). Always use these
  functions for "latest" values, never `getBetween(0, now)`.
- Give the aggregation when you know it (values you stored yourself): one collection read instead of six.
- Read only the period you need with `getBetween`; for long periods, process them in slices (one day at a time).
- Numbers: compare with `((Number) v).doubleValue()`; an integer value is a `Long`, not an `Integer`.

## Deleting the data of a device

`dataStoreService.delete(deviceId)` (or `delete(device)`) removes all the data of a device: non aggregated values,
aggregated values in MongoDB (hourly, daily) and the files of the archived months. Returns the number of values removed
from MongoDB. Call it once the device is deleted (no more frames); it can be called again (returns 0 when nothing is
left, removes what a running aggregation stored meanwhile). Never call it to "reset" a device that keeps receiving
data: the history is lost, files included.

## Computing data from the frames: the pivot processor chain

To compute values each time a frame is received (derived values), register a processor in the pivot chain, after the
decoded data processor (id `"0"`). The processors run one after the other, in **ascending string order** of their
id, in the same thread: the values stored by `"0"` are already readable by the next ones. Use ids that sort after
`"0"` as strings (`"1"`, `"2"`...; note that `"10"` sorts before `"2"`). The id `"0"` can be replaced to change the
decoded data processing itself.

```java
@PostConstruct
void init() { DefaultProcessorForPivot.addProcessor("1", myComputedDataService::process); }

@PreDestroy
void stop() { DefaultProcessorForPivot.removeProcessor("1"); }
```

A processor must never throw (an exception is logged by the chain, the frame is not retried) and must be fast: it
runs for every frame. Catch the `IT*` exceptions, log them with the `[module]` prefix, without values that may be
personal or secret. See the complete example in the asset.

## Errors

| Slug | Exception | Cause |
|---|---|---|
| `data-store-device-invalid` | `ITParseException` | device null or without id; `delete` with an id not matching `[A-Za-z0-9_-]{1,64}` |
| `data-store-name-invalid` | `ITParseException` | name null or not matching `[A-Za-z0-9_-]{1,64}` |
| `data-store-type-invalid` | `ITParseException` | point without type |
| `data-store-time-invalid` | `ITParseException` | negative time or time in the future |
| `data-store-family-invalid` | `ITParseException` | `storeFamilyValues` without family or data structure |
| `data-store-field-unknown` | `ITParseException` | `storeFamilyValues` with a name not in the family |
| `data-value-invalid` | `ITParseException` | value not matching the type (NaN, text for a number...) |
| `data-array-too-large` | `ITParseException` | array above `data.array.max.size` (256) |
| `data-device-key-missing` | `ITParseException` | the device key can't be created (encrypted value) |
| `data-store-count-invalid` | `ITParseException` | `getLastN` with n < 1 or above the maximum |
| `data-store-period-invalid` | `ITParseException` | negative start or end before the start |
| `data-store-value-not-found` | `ITNotFoundException` | `getLast` on a field without value |
| `data-store-too-many-values` | `ITOverQuotaException` | `getBetween` period with too many values |
| `data-store-delete-failed` | `ITParseException` | `delete`: non aggregated values not removed (call again) |
| `data-aggr-delete-failed` | `ITParseException` | `delete`: aggregated values not removed (call again) |
| `data-aggr-file-delete-failed` | `ITParseException` | `delete`: files not removed (call again) |

Translations: `doc/modules/data/i18n.md`.

## Checklist

- [ ] The device comes from `DeviceCache` (and the family from `DeviceFamilyCache` when it describes the values).
- [ ] Rights checked through the devices module when the service acts for a user; none otherwise.
- [ ] Each value has a name, a type and the right aggregation; encrypted when it is personal or secret.
- [ ] The values of a device at the same time are stored in one call; the time is the measure time, not now, when
      it is known.
- [ ] Values to display on the front-end are fields of the device family, stored with `fromField` /
      `storeFamilyValues`.
- [ ] Latest values read with `getLast` / `getLastN`, periods with `getBetween` on bounded periods; aggregation given
      when known.
- [ ] `ITParseException`, `ITNotFoundException`, `ITOverQuotaException` handled; logs in English with the module
      prefix, without the values of encrypted fields.
- [ ] A pivot processor uses an id after `"0"`, never throws, is removed in `@PreDestroy`.
- [ ] No direct access to the `data_raw_*` collections.
