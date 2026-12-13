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
import com.disk91.common.tools.exceptions.ITOverQuotaException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.DataCollection;
import com.disk91.data.interfaces.DataStorePoint;
import com.disk91.data.interfaces.DataStoreValue;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.devices.config.DevicesConfig;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.devices.services.DeviceCache;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.model.Filters;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

/**
 * Data store: the single entry point to store data points of a device in the non aggregated data, for the decoded
 * data processor and for any custom service (data from another source, computed data). The caller gives the device
 * and the values with their description; the service converts the values into their type, computes the aggregation
 * time from the device timezone, encrypts the encrypted values with the device key (created when the device has
 * none) and inserts each value into the time series collection of its aggregation.
 * The points of a call are all validated before anything is stored: an invalid point rejects the call.
 * The read functions return the values of one field of a device (latest, last n, period), decrypted: they search all
 * the collections (the aggregation of a field may change over time) unless the caller gives the aggregation.
 */
@Service
public class DataStoreService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Same rule as the device family field names
    protected static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_\\-]{1,64}$");

    // Latest values search: the first window covers LAST_FIRST_WINDOW_SPANS bucket spans before now, each next window
    // is LAST_WINDOW_FACTOR times larger, after LAST_WINDOW_STEPS windows the whole history is searched
    protected static final int LAST_FIRST_WINDOW_SPANS = 2;
    protected static final int LAST_WINDOW_FACTOR = 8;
    protected static final int LAST_WINDOW_STEPS = 4;

    // Search without upper time limit
    protected static final long NO_END = Long.MAX_VALUE;

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected DevicesConfig devicesConfig;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataAggregationArchiveService dataAggregationArchiveService;

    private final ObjectMapper mapper = new ObjectMapper();

    // Activity counter, for the monitoring
    protected final AtomicLong valuesStored = new AtomicLong(0);

    /**
     * Store one data point of a device
     * @param device - device the value belongs to (id and timezone are used)
     * @param point - data point
     * @return the number of values stored (1)
     * @throws ITParseException - invalid device, name, type, time or value; encryption failure
     */
    public int store(Device device, DataStorePoint point) throws ITParseException {
        return store(device, List.of(point));
    }

    /**
     * Store data points of a device, each one in the collection of its aggregation. The points are validated and
     * converted first, nothing is stored when one of them is invalid.
     * @param device - device the values belong to (id and timezone are used)
     * @param points - data points, a point with a time of 0 gets the time of the storage
     * @return the number of values stored
     * @throws ITParseException - invalid device (data-store-device-invalid), name (data-store-name-invalid), type
     *                            (data-store-type-invalid), time (data-store-time-invalid) or value (data-value-invalid,
     *                            data-array-too-large); encryption failure (data-device-key-missing)
     */
    public int store(Device device, List<DataStorePoint> points) throws ITParseException {
        if ( device == null || device.getId() == null || device.getId().isEmpty() ) throw new ITParseException("data-store-device-invalid");
        if ( points == null || points.isEmpty() ) return 0;

        long now = Now.NowUtcMs();
        long maxTime = now + dataConfig.getDataTimeFutureToleranceMs();
        String serverKey = devicesConfig.getDevicesDataEncryptionKey();
        Device keyed = device;

        // Validate and build all the measurements before storing anything
        EnumMap<DataCollection, List<Document>> byCollection = new EnumMap<>(DataCollection.class);
        for ( DataStorePoint p : points ) {
            if ( p == null || p.getName() == null || !NAME_PATTERN.matcher(p.getName()).matches() ) throw new ITParseException("data-store-name-invalid");
            if ( p.getType() == null ) throw new ITParseException("data-store-type-invalid");
            long timeMs = ( p.getTimeMs() > 0 ) ? p.getTimeMs() : now;
            if ( p.getTimeMs() < 0 || timeMs > maxTime ) throw new ITParseException("data-store-time-invalid");

            JsonNode n = ( p.getValue() instanceof JsonNode j ) ? j : mapper.valueToTree(p.getValue());
            Object value = DataValueConverter.fromJson(n, p.getType(), p.isArray(), dataConfig.getDataStringMaxLength(), dataConfig.getDataArrayMaxSize());

            DataRawValue v = new DataRawValue();
            if ( p.isEncrypted() ) {
                // An encrypted value is never stored in clear
                keyed = ensureDeviceKey(keyed);
                v.setValue(encryptValue(keyed, value, serverKey));
                v.setEncrypted(true);
            } else {
                v.setValue(value);
            }
            v.setDeviceId(device.getId());
            v.setName(p.getName());
            v.setTimeMs(timeMs);
            v.setAggregationTimeMs(device.getAggregationTimeMs(timeMs));
            byCollection.computeIfAbsent(DataCollection.fromAggregation(p.getAggregation()), k -> new ArrayList<>()).add(v.toDocument());
        }

        // One bulk insert per time series collection, raw documents (no mapping metadata stored)
        int count = 0;
        for ( Map.Entry<DataCollection, List<Document>> e : byCollection.entrySet() ) {
            mongoTemplate.getCollection(e.getKey().getCollectionName()).insertMany(e.getValue());
            count += e.getValue().size();
        }
        valuesStored.addAndGet(count);
        log.debug("[data] {} values stored for device {}", count, device.getId());
        return count;
    }

    /**
     * Store values of a device described by its device family: the name, type, aggregation, array and encryption of
     * each value are those of the family field with the same name. Null values are ignored.
     * @param device - device the values belong to
     * @param family - device family giving the description of the values (usually the family of the device)
     * @param timeMs - real UTC time of the values (ms since epoch), 0 for the time of the storage
     * @param values - values by field name
     * @return the number of values stored
     * @throws ITParseException - no family (data-store-family-invalid), name not in the family
     *                            (data-store-field-unknown), and the errors of store()
     */
    public int storeFamilyValues(Device device, DeviceFamily family, long timeMs, Map<String, Object> values) throws ITParseException {
        if ( family == null || family.getDataStruct() == null ) throw new ITParseException("data-store-family-invalid");
        if ( values == null || values.isEmpty() ) return 0;
        HashMap<String, DevFamilyField> fields = new HashMap<>();
        for ( DevFamilyField f : family.getDataStruct() ) {
            if ( f != null && f.getName() != null ) fields.put(f.getName(), f);
        }
        ArrayList<DataStorePoint> points = new ArrayList<>(values.size());
        for ( Map.Entry<String, Object> e : values.entrySet() ) {
            if ( e.getValue() == null ) continue;
            DevFamilyField f = fields.get(e.getKey());
            if ( f == null ) throw new ITParseException("data-store-field-unknown");
            points.add(DataStorePoint.fromField(f, e.getValue()).at(timeMs));
        }
        return store(device, points);
    }

    // ==========================
    // Read

    /**
     * Get the latest value of a field of a device
     * @param device - device the value belongs to
     * @param name - field name
     * @param type - field type, used to convert the decrypted values; null returns them as strings
     * @param aggregation - aggregation of the field to search only its collection, null to search all the collections
     * @return the latest value (the most recent time)
     * @throws ITParseException - invalid device or name
     * @throws ITNotFoundException - no value (data-store-value-not-found)
     */
    public DataStoreValue getLast(Device device, String name, DeviceFamilyFieldType type, DeviceFamilyAggregation aggregation)
            throws ITParseException, ITNotFoundException {
        List<DataStoreValue> r = getLastN(device, name, type, aggregation, 1);
        if ( r.isEmpty() ) throw new ITNotFoundException("data-store-value-not-found");
        return r.getFirst();
    }

    /**
     * Get the latest value of a field of the device family, all the collections are searched
     * @param device - device the value belongs to
     * @param field - device family field
     * @return the latest value
     * @throws ITParseException - invalid device or field
     * @throws ITNotFoundException - no value (data-store-value-not-found)
     */
    public DataStoreValue getLast(Device device, DevFamilyField field) throws ITParseException, ITNotFoundException {
        if ( field == null ) throw new ITParseException("data-store-name-invalid");
        return getLast(device, field.getName(), field.getType(), null);
    }

    /**
     * Get the last n values of a field of a device, the most recent first. The search starts with a window close to
     * now and is widened only when it holds less than n values: the time series collections then read the recent
     * buckets only, instead of all the buckets of the field (whole history) for a search without time limit.
     * @param device - device the values belong to
     * @param name - field name
     * @param type - field type, used to convert the decrypted values; null returns them as strings
     * @param aggregation - aggregation of the field to search only its collection, null to search all the collections
     * @param n - number of values, 1 to data.store.read.max.values
     * @return up to n values, the most recent first, empty when there is none
     * @throws ITParseException - invalid device, name or count (data-store-count-invalid)
     */
    public List<DataStoreValue> getLastN(Device device, String name, DeviceFamilyFieldType type, DeviceFamilyAggregation aggregation, int n)
            throws ITParseException {
        checkRead(device, name);
        if ( n < 1 || n > dataConfig.getDataStoreReadMaxValues() ) throw new ITParseException("data-store-count-invalid");
        Map<String, DeviceFamilyFieldType> fields = Map.of(name, ( type != null ) ? type : DeviceFamilyFieldType.STRING);

        // Progressive windows, the values of a window are more recent than all the values outside of it
        long window = LAST_FIRST_WINDOW_SPANS * Math.max(dataConfig.getDataRawBucketSpanHours(), 1) * 3_600_000L;
        long now = Now.NowUtcMs();
        for ( int step = 0 ; step < LAST_WINDOW_STEPS ; step++ ) {
            List<DataStoreValue> r = readValues(device, fields, aggregation, Math.max(now - window, 0), NO_END, true, n);
            if ( r.size() >= n || now - window <= 0 ) return r;
            window *= LAST_WINDOW_FACTOR;
        }
        return readValues(device, fields, aggregation, 0, NO_END, true, n);
    }

    /**
     * Get the last n values of a field of the device family, all the collections are searched
     * @param device - device the values belong to
     * @param field - device family field
     * @param n - number of values, 1 to data.store.read.max.values
     * @return up to n values, the most recent first
     * @throws ITParseException - invalid device, field or count
     */
    public List<DataStoreValue> getLastN(Device device, DevFamilyField field, int n) throws ITParseException {
        if ( field == null ) throw new ITParseException("data-store-name-invalid");
        return getLastN(device, field.getName(), field.getType(), null, n);
    }

    /**
     * Get the values of a field of a device over a period, the oldest first
     * @param device - device the values belong to
     * @param name - field name
     * @param type - field type, used to convert the decrypted values; null returns them as strings
     * @param aggregation - aggregation of the field to search only its collection, null to search all the collections
     * @param fromMs - start of the period (ms since epoch), included
     * @param toMs - end of the period (ms since epoch), included
     * @return the values, the oldest first, empty when there is none
     * @throws ITParseException - invalid device, name or period (data-store-period-invalid)
     * @throws ITOverQuotaException - more than data.store.read.max.values values (data-store-too-many-values),
     *                                use a shorter period
     */
    public List<DataStoreValue> getBetween(Device device, String name, DeviceFamilyFieldType type, DeviceFamilyAggregation aggregation, long fromMs, long toMs)
            throws ITParseException, ITOverQuotaException {
        checkRead(device, name);
        if ( fromMs < 0 || toMs < fromMs ) throw new ITParseException("data-store-period-invalid");
        int max = dataConfig.getDataStoreReadMaxValues();
        List<DataStoreValue> r = readValues(device, Map.of(name, ( type != null ) ? type : DeviceFamilyFieldType.STRING), aggregation, fromMs, toMs, false, max + 1);
        if ( r.size() > max ) throw new ITOverQuotaException("data-store-too-many-values");
        return r;
    }

    /**
     * Get the values of a field of the device family over a period, all the collections are searched
     * @param device - device the values belong to
     * @param field - device family field
     * @param fromMs - start of the period (ms), included
     * @param toMs - end of the period (ms), included
     * @return the values, the oldest first
     * @throws ITParseException - invalid device, field or period
     * @throws ITOverQuotaException - more than data.store.read.max.values values
     */
    public List<DataStoreValue> getBetween(Device device, DevFamilyField field, long fromMs, long toMs) throws ITParseException, ITOverQuotaException {
        if ( field == null ) throw new ITParseException("data-store-name-invalid");
        return getBetween(device, field.getName(), field.getType(), null, fromMs, toMs);
    }

    /**
     * Read the values of fields of a device over a period, used by the read functions and the data query API. The
     * collections are read in parallel, each one returns at most limit values; the merged result is sorted by time
     * and limited. The encrypted values are decrypted with the device key, a value that can't be decrypted is skipped.
     * @param device - device the values belong to
     * @param fields - field names (already validated) with their type, used to convert the decrypted values
     * @param aggregation - aggregation of the fields to search only their collection, null to search all of them
     * @param fromMs - start of the period (ms), included
     * @param toMs - end of the period (ms), included, NO_END for no limit
     * @param newestFirst - sort the values from the most recent
     * @param limit - maximum number of values returned
     * @return the values sorted by time
     */
    public List<DataStoreValue> readValues(Device device, Map<String, DeviceFamilyFieldType> fields, DeviceFamilyAggregation aggregation,
                                           long fromMs, long toMs, boolean newestFirst, int limit) {
        ArrayList<String> names = new ArrayList<>(fields.keySet());
        List<DataCollection> collections = ( aggregation != null ) ? List.of(DataCollection.fromAggregation(aggregation)) : List.of(DataCollection.values());
        Sort.Direction direction = newestFirst ? Sort.Direction.DESC : Sort.Direction.ASC;

        ArrayList<DataStoreValue> r = new ArrayList<>();
        try (ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor()) {
            ArrayList<Future<List<Document>>> futures = new ArrayList<>();
            for ( DataCollection c : collections ) {
                futures.add(ex.submit(() -> {
                    // Index / shard key { meta.deviceId, meta.name, time }
                    Criteria cr = Criteria.where(DataRawValue.F_META_DEVICE_ID).is(device.getId())
                            .and(DataRawValue.F_META_NAME).in(names)
                            .and(DataRawValue.F_TIME).gte(new Date(fromMs));
                    if ( toMs != NO_END ) cr = cr.lte(new Date(toMs));
                    Query q = new Query(cr);
                    q.fields().include(DataRawValue.F_META_NAME, DataRawValue.F_TIME, DataRawValue.F_AGGREGATION_TIME, DataRawValue.F_VALUE, DataRawValue.F_ENCRYPTED_VALUE);
                    q.with(Sort.by(direction, DataRawValue.F_TIME)).limit(limit);
                    return mongoTemplate.find(q, Document.class, c.getCollectionName());
                }));
            }
            Device keyed = device;
            String serverKey = devicesConfig.getDevicesDataEncryptionKey();
            for ( Future<List<Document>> fu : futures ) {
                for ( Document doc : fu.get() ) {
                    DataRawValue rv = DataRawValue.fromDocument(doc);
                    if ( rv == null || !fields.containsKey(rv.getName()) ) continue;
                    Object v = rv.getValue();
                    if ( rv.isEncrypted() ) {
                        // The device given by the caller may have been read before its key creation
                        if ( !keyed.hasDataEncryptionKey() ) keyed = reloadDevice(keyed);
                        v = decryptValue(keyed, v, fields.get(rv.getName()), serverKey);
                        if ( v == null ) continue;
                    }
                    r.add(new DataStoreValue(rv.getName(), rv.getTimeMs(), rv.getAggregationTimeMs(), v));
                }
            }
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            log.error("[data] Values reading of device {} interrupted", device.getId());
            return new ArrayList<>();
        } catch (ExecutionException x) {
            if ( x.getCause() instanceof RuntimeException rx ) throw rx;
            log.error("[data] Values of device {} can't be read: {}", device.getId(), ( x.getCause() != null ) ? x.getCause().getClass().getSimpleName() : "unknown");
            return new ArrayList<>();
        }
        Comparator<DataStoreValue> byTime = Comparator.comparingLong(DataStoreValue::getTimeMs);
        r.sort(newestFirst ? byTime.reversed() : byTime);
        return ( r.size() > limit ) ? new ArrayList<>(r.subList(0, limit)) : r;
    }

    /**
     * Check the parameters common to the read functions
     * @param device - device
     * @param name - field name
     * @throws ITParseException - invalid device or name
     */
    protected void checkRead(Device device, String name) throws ITParseException {
        if ( device == null || device.getId() == null || device.getId().isEmpty() ) throw new ITParseException("data-store-device-invalid");
        if ( name == null || !NAME_PATTERN.matcher(name).matches() ) throw new ITParseException("data-store-name-invalid");
    }

    /**
     * Read the device again from the database, to get a key created after the caller read it
     * @param device - device
     * @return the stored device, the given one when not found
     */
    protected Device reloadDevice(Device device) {
        Device d = devicesRepository.findOneDeviceById(device.getId());
        return ( d != null ) ? d : device;
    }

    // ==========================
    // Deletion

    /**
     * Delete all the data of a device: the non aggregated values of all the collections, the aggregated values in
     * MongoDB (hourly, daily) and the files of the archived months. The non aggregated values are removed first, so a
     * later aggregation finds nothing for the device. To be called once the device is deleted (no more values): an
     * aggregation job already running on another thread or instance may still store results read before the deletion.
     * @param deviceId - device id
     * @return the number of values and aggregated values removed from MongoDB
     * @throws ITParseException - invalid device id (data-store-device-invalid), database or file failure
     *                            (data-store-delete-failed, data-aggr-delete-failed, data-aggr-file-delete-failed)
     */
    public long delete(String deviceId) throws ITParseException {
        if ( deviceId == null || !NAME_PATTERN.matcher(deviceId).matches() ) {
            // The id is used in database filters and file paths
            log.error("[data] Data deletion refused for an invalid device id");
            throw new ITParseException("data-store-device-invalid");
        }
        long t0 = Now.NowUtcMs();
        long raw = 0;
        try ( ExecutorService ex = Executors.newVirtualThreadPerTaskExecutor() ) {
            ArrayList<Future<Long>> futures = new ArrayList<>();
            for ( DataCollection c : DataCollection.values() ) {
                // Shard key / index prefix: routed to the shard of the device
                futures.add(ex.submit(() -> mongoTemplate.getCollection(c.getCollectionName())
                        .deleteMany(Filters.eq(DataRawValue.F_META_DEVICE_ID, deviceId)).getDeletedCount()));
            }
            for ( Future<Long> f : futures ) raw += f.get();
        } catch (InterruptedException x) {
            Thread.currentThread().interrupt();
            log.error("[data] Values deletion of device {} interrupted", deviceId);
            throw new ITParseException("data-store-delete-failed");
        } catch (ExecutionException x) {
            log.error("[data] Values of device {} can't be removed: {}", deviceId, ( x.getCause() != null ) ? x.getCause().getClass().getSimpleName() : "unknown");
            throw new ITParseException("data-store-delete-failed");
        }
        DataAggregationArchiveService.DeviceDeletion aggr = dataAggregationArchiveService.deleteDevice(deviceId);
        log.info("[data] Data of device {} removed: {} values, {} aggregated values, {} files in {} ms",
                deviceId, raw, aggr.values(), aggr.files(), Now.NowUtcMs() - t0);
        return raw + aggr.values();
    }

    /**
     * Delete all the data of a device, see delete(String)
     * @param device - device
     * @return the number of values and aggregated values removed from MongoDB
     * @throws ITParseException - invalid device, database or file failure
     */
    public long delete(Device device) throws ITParseException {
        if ( device == null ) throw new ITParseException("data-store-device-invalid");
        return delete(device.getId());
    }

    // ==========================
    // Aggregations

    /**
     * Get a device with its data encryption key, for the aggregations of its encrypted values
     * @param deviceId - device id
     * @return the device, null when it does not exist anymore or has no key
     */
    public Device getKeyedDevice(String deviceId) {
        try {
            Device d = deviceCache.getDevice(deviceId);
            if ( !d.hasDataEncryptionKey() ) d = reloadDevice(d);
            return d.hasDataEncryptionKey() ? d : null;
        } catch (ITNotFoundException x) {
            return null;
        }
    }

    /**
     * Decrypt a stored encrypted scalar value (raw or aggregated) into its clear string
     * @param d - device, with its key
     * @param stored - encrypted value as stored
     * @return the clear string, null when it can't be decrypted (logged)
     */
    public String decryptToString(Device d, Object stored) {
        if ( d == null || stored == null ) return null;
        try {
            return d.decryptString(String.valueOf(stored), devicesConfig.getDevicesDataEncryptionKey());
        } catch (ITParseException x) {
            log.error("[data] An encrypted value of device {} can't be decrypted ({})", d.getId(), x.getMessage());
            return null;
        }
    }

    /**
     * Decrypt a stored encrypted value (scalar or list of encrypted values) into its typed clear value
     * @param d - device, with its key
     * @param stored - encrypted value as stored
     * @param type - field type of the clear value
     * @return the clear value, null when it can't be decrypted (logged)
     */
    public Object decryptStored(Device d, Object stored, DeviceFamilyFieldType type) {
        if ( d == null || stored == null ) return null;
        return decryptValue(d, stored, type, devicesConfig.getDevicesDataEncryptionKey());
    }

    /**
     * Encrypt an aggregated scalar value with the device key, an aggregate of encrypted values is never stored in clear
     * @param d - device, with its key
     * @param value - clear value
     * @return the encrypted string
     * @throws ITParseException - when the encryption fails
     */
    public String encryptScalar(Device d, Object value) throws ITParseException {
        if ( d == null || value == null ) throw new ITParseException("data-device-key-missing");
        return d.encrypt(String.valueOf(value), devicesConfig.getDevicesDataEncryptionKey());
    }

    /**
     * Decrypt a stored encrypted value (string, or list of strings for an array) and convert it into its type
     * @param d - device, with its key
     * @param v - stored value
     * @param type - field type
     * @param serverKey - devices data encryption key
     * @return the clear value, null when it can't be decrypted
     */
    protected Object decryptValue(Device d, Object v, DeviceFamilyFieldType type, String serverKey) {
        try {
            if ( v instanceof List<?> l ) {
                ArrayList<Object> r = new ArrayList<>(l.size());
                for ( Object o : l ) r.add(DataValueConverter.fromString(d.decryptString(String.valueOf(o), serverKey), type));
                return r;
            }
            return DataValueConverter.fromString(d.decryptString(String.valueOf(v), serverKey), type);
        } catch (ITParseException x) {
            log.error("[data] An encrypted value of device {} can't be decrypted ({})", d.getId(), x.getMessage());
            return null;
        }
    }

    /**
     * Encrypt a value with the device key, an array is encrypted value by value
     * @param device - device, with its key
     * @param value - value to encrypt
     * @param serverKey - devices data encryption key
     * @return the encrypted string, or a list of encrypted strings
     * @throws ITParseException - when the encryption fails
     */
    protected Object encryptValue(Device device, Object value, String serverKey) throws ITParseException {
        if ( value instanceof List<?> l ) {
            ArrayList<String> r = new ArrayList<>(l.size());
            for ( String s : DataValueConverter.toStrings(l) ) r.add(device.encrypt(s, serverKey));
            return r;
        }
        return device.encrypt(String.valueOf(value), serverKey);
    }

    /**
     * Make sure the device has a data encryption key. Devices created before the encryption support have none: the
     * key is created and saved only when the device still has none in the database (concurrent frames, several
     * instances), then the device is read again to use the key really stored.
     * @param device - device
     * @return the device with its key
     * @throws ITParseException - when the key can't be created (data-device-key-missing)
     */
    protected Device ensureDeviceKey(Device device) throws ITParseException {
        if ( device.hasDataEncryptionKey() ) return device;
        Device withKey = device.clone();
        withKey.createKey();
        mongoTemplate.updateFirst(
                new Query(Criteria.where("_id").is(device.getId()).orOperator(
                        Criteria.where("dataEncryptionKey").exists(false),
                        Criteria.where("dataEncryptionKey").is(null)
                )),
                new Update().set("dataEncryptionKey", withKey.getDataEncryptionKey()),
                Device.class
        );
        deviceCache.flushDevice(device.getId());
        Device stored = devicesRepository.findOneDeviceById(device.getId());
        if ( stored == null || !stored.hasDataEncryptionKey() ) throw new ITParseException("data-device-key-missing");
        log.info("[data] Data encryption key created for device {}", device.getId());
        return stored;
    }

    // ==========================
    // Monitoring

    public long getValuesStored() { return valuesStored.get(); }
}
