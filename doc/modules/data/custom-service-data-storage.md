# Custom service data storage

How a custom service stores data points of a device (data coming from another source, values computed from other
data) in the non aggregated data of the data module, the same way as the values extracted from the frames.

A skill for writing such a service (rules, reading functions, pivot processor chain, complete example):
[skill_custom_data_storage](skills/skill_custom_data_storage/SKILL.md).

## Usage

`DataStoreService` (`com.disk91.data.services.DataStoreService`) is the single entry point to store data points of a
device. The decoded data processor uses it, and any custom service can use it to store data coming from another source
or computed from other data. The caller gives the **device** and the **values with their description**; the service
does the rest:

- converts each value into its type, with the same tolerant rules as the decoded payload (`DataValueConverter`);
- uses the storage time when the point has no time;
- computes the aggregation time from the device timezone;
- encrypts the encrypted values with the device key, and creates the key when the device has none;
- inserts each value into the time series collection of its aggregation.

All the points of a call are validated before anything is stored: one invalid point rejects the whole call
(`ITParseException`). The inserts of one call are done per collection, they are not one transaction.

A point (`DataStorePoint`, `com.disk91.data.interfaces.DataStorePoint`) is described by the caller, or by a field of
the device family:

```java
import com.disk91.data.interfaces.DataStorePoint;
import com.disk91.data.services.DataStoreService;

@Autowired
protected DataStoreService dataStoreService;

// Values described by the caller (computed data, other source)
dataStoreService.store(device, List.of(
        DataStorePoint.of("dewPoint", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, 12.4).at(timeMs),
        DataStorePoint.of("alarms", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.COUNT, 2).at(timeMs),
        DataStorePoint.of("levels", DeviceFamilyFieldType.INTEGER, null, List.of(1, 2, 3)).asArray(),  // time = now
        DataStorePoint.of("secret", DeviceFamilyFieldType.STRING, null, "S3").encrypted()
));

// Values described by the device family: name, type, aggregation, array and encryption of the family fields
dataStoreService.storeFamilyValues(device, family, timeMs, Map.of("temperature", 21.5, "code", "A1B2"));

// One point, described by a family field
dataStoreService.store(device, DataStorePoint.fromField(familyField, value).at(timeMs));
```

| Point property | Default | Rule |
|---|---|---|
| `name` | required | same rule as the family field names: `[A-Za-z0-9_-]`, 1 to 64 characters |
| `type` | required | `STRING`, `INTEGER`, `DOUBLE`, `BOOLEAN`; the value is converted into it |
| `aggregation` | `NONE` | gives the collection |
| `asArray()` | not an array | the value is a list (or a Java array) of values of the type |
| `encrypted()` | clear | stored encrypted with the device key |
| `at(timeMs)` | storage time | real UTC time (ms), at most `data.time.future.tolerance.ms` in the future |

The device must be read by the caller (`DeviceCache`). Its id and timezone are used, nothing else, and the service does
not check any user right: the caller is a backend service. Only the fields of the device family data structure can be
read by the data query API: a value stored with another name is kept, but the API does not return it.

Storage errors (`ITParseException`): `data-store-device-invalid`, `data-store-name-invalid`, `data-store-type-invalid`,
`data-store-time-invalid`, `data-store-family-invalid`, `data-store-field-unknown` (name not in the family,
`storeFamilyValues`), `data-value-invalid`, `data-array-too-large`, `data-device-key-missing`.

## Reading the data

The same service reads the values of **one field of one device**. The values are returned decrypted, as
`DataStoreValue` (`com.disk91.data.interfaces.DataStoreValue`): `name`, `timeMs` (real UTC time),
`aggregationTimeMs` and `value` (native type: Long, Double, Boolean, String, a list for an array).

```java
import com.disk91.data.interfaces.DataStoreValue;

// Latest value (ITNotFoundException data-store-value-not-found when there is none)
DataStoreValue last = dataStoreService.getLast(device, "dewPoint", DeviceFamilyFieldType.DOUBLE, null);
DataStoreValue lastTemp = dataStoreService.getLast(device, familyField);

// Last n values, the most recent first (fewer when there are not enough)
List<DataStoreValue> last10 = dataStoreService.getLastN(device, "dewPoint", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, 10);

// Values of a period, the oldest first, both bounds included
List<DataStoreValue> day = dataStoreService.getBetween(device, "dewPoint", DeviceFamilyFieldType.DOUBLE, null, fromMs, toMs);
```

| Parameter | Rule |
|---|---|
| `device` | device the values belong to; when it was read before the creation of its key, it is read again to decrypt |
| `name` | field name, same rule as for the storage |
| `type` | field type, used to convert the decrypted values; `null` returns the decrypted values as strings. The other values keep their stored type |
| `aggregation` | `null` searches the 7 collections in parallel: a field may change of aggregation, its older values stay in the former collection. Given, only the collection of this aggregation is searched (one query instead of seven). The variants taking a `DevFamilyField` search all the collections |
| `n` | 1 to `data.store.read.max.values` |
| `fromMs`, `toMs` | period in ms, both included; more than `data.store.read.max.values` values raise `ITOverQuotaException` (`data-store-too-many-values`): read a shorter period |

**Latest values optimization**: in a time series collection, a "latest values" search without time limit reads all
the buckets of the field, its whole history (MongoDB sorts on the buckets, then applies the limit), even for one
value. `getLastN` (and `getLast`, which is `getLastN` with `n = 1`) searches first a window close to now (2 bucket
spans, 2 days by default), then a window 8 times larger (16 days, 128 days, 1024 days), then the whole history, and
stops as soon as a window holds `n` values. The values of a window are more recent than all the values outside of it,
so the result is exact. Measured on a field with 30 days of data (15 minute period): 3 buckets read instead of 31 for
the latest value, 8 instead of 31 for the last 10 values over 7 days. A device silent for a long time costs a few
more queries.

The data query API uses the same read path (`DataStoreService.readValues`).

Read errors: `data-store-device-invalid`, `data-store-name-invalid`, `data-store-count-invalid`,
`data-store-period-invalid` (`ITParseException`), `data-store-value-not-found` (`ITNotFoundException`),
`data-store-too-many-values` (`ITOverQuotaException`).

## Deleting the data of a device

`DataStoreService.delete(deviceId)` (or `delete(device)`) removes **all** the data of a device:

1. the non aggregated values of the 7 collections `data_raw_*` (in parallel, routed to the shard of the device);
2. the aggregated values in MongoDB, hourly and daily, of all the aggregation methods (`data_hour_*`, `data_day_*`);
3. the files of the archived months (`{root}/aggr/{h1}/{h2}/{deviceId}/`, with the empty parent directories).

The non aggregated values are removed first: an aggregation run afterward finds nothing for the device. Steps 2 and 3
wait for the end of an export / reload of archived months running on the same instance, so a deleted device is not
written again in a file. Returns the number of values removed from MongoDB (non aggregated + aggregated), logs the
detail (`Data of device <id> removed: <n> values, <n> aggregated values, <n> files`). Can be called again: nothing to
remove returns 0.

Call it **once the device is deleted** (no more frames): an aggregation job already running when the deletion happens
(other thread or instance) may still store results it read before. Calling it again later removes them.

Errors: `data-store-device-invalid` (id null or not matching `[A-Za-z0-9_-]{1,64}`, logged: the id is used in file
paths), `data-store-delete-failed`, `data-aggr-delete-failed` (database), `data-aggr-file-delete-failed` (files)
(`ITParseException`). A failure can be fixed by calling it again.

## What is stored

Each value becomes one measurement of the time series collection of its aggregation (see the Storage section of the
[data module](README.md)): device, name, real time, aggregation time and value (or encrypted value). The type, array
flag and aggregation are not stored: they are given by the value, the collection and the device family.

The translations of the error slugs are in [i18n.md](i18n.md).
