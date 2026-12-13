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
package com.disk91.data.aggregators;

import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataStoreService;
import com.disk91.devices.mdb.entities.Device;
import com.mongodb.MongoException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.Sorts;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Optional;

/**
 * Common tools of the aggregators of a collection: selection of the raw values of a local hour, streaming read,
 * decryption of the encrypted values with the device key, encryption of the results, batched storage of the results,
 * last raw value before a period.
 */
public abstract class DataAbstractAggregator implements DataAggregator {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Results stored per write to the target, the results are written once the period is fully read
    protected static final int STORE_BATCH = 5000;
    protected static final int READ_BATCH = 2000;
    // Stop request checked every STOP_CHECK raw values
    protected static final int STOP_CHECK = 1000;
    protected static final long H = DataAggregationClock.HOUR_MS;

    public static final String F_ENCRYPTED = "encrypted";

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataStoreService dataStoreService;

    @Autowired
    protected DataConfig dataConfig;

    /**
     * Consumer of the raw values, can stop the read with an exception
     */
    @FunctionalInterface
    protected interface RawConsumer {
        void accept(DataRawValue v) throws ITParseException;
    }

    // ==========================
    // Raw values

    /**
     * Raw values of the local period of the job (hour or day): aggregation time in the period, real time in the raw
     * window (selection of the time series buckets)
     * @param ctx - job context
     * @return the filter
     */
    protected Bson periodFilter(DataAggregationContext ctx) {
        return Filters.and(
                Filters.gte(DataRawValue.F_AGGREGATION_TIME, new Date(ctx.getFromMs())),
                Filters.lt(DataRawValue.F_AGGREGATION_TIME, new Date(ctx.getToMs())),
                Filters.gte(DataRawValue.F_TIME, new Date(ctx.getRawFromMs())),
                Filters.lt(DataRawValue.F_TIME, new Date(ctx.getRawToMs()))
        );
    }

    protected MongoCollection<Document> rawCollection() {
        return mongoTemplate.getCollection(getCollection().getCollectionName());
    }

    /**
     * Stream the raw values of the local period of the job (hour or day), in no particular order
     * @param ctx - job context
     * @param consumer - called for each valid raw value
     * @throws ITParseException - read failure (data-aggr-source-read-failed), stop requested (data-aggr-job-interrupted)
     */
    protected void streamRaw(DataAggregationContext ctx, RawConsumer consumer) throws ITParseException {
        long n = 0;
        try ( MongoCursor<Document> c = rawCollection().find(periodFilter(ctx))
                .projection(rawProjection())
                .batchSize(READ_BATCH)
                .iterator() ) {
            while ( c.hasNext() ) {
                DataRawValue rv = DataRawValue.fromDocument(c.next());
                if ( ++n % STOP_CHECK == 0 && ctx.isStopRequested() ) throw new ITParseException("data-aggr-job-interrupted");
                if ( rv == null || rv.getDeviceId() == null || rv.getName() == null ) continue;
                consumer.accept(rv);
            }
        } catch (MongoException x) {
            log.error("[data] Values of {} for {} can't be read: {}", getCollection().getCollectionName(), label(ctx), x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-source-read-failed");
        }
    }

    /**
     * Last raw value of a device field before the local hour of the job, within the lookback window
     * (data.aggr.counter.lookback.hours), using the index device, name, time
     * @param ctx - job context
     * @param deviceId - device
     * @param name - field name
     * @return the value, null when none
     */
    protected DataRawValue findLastBefore(DataAggregationContext ctx, String deviceId, String name) {
        long lookback = Math.max(0, dataConfig.getDataAggrCounterLookbackHours()) * H;
        if ( lookback == 0 ) return null;
        Bson f = Filters.and(
                Filters.eq(DataRawValue.F_META_DEVICE_ID, deviceId),
                Filters.eq(DataRawValue.F_META_NAME, name),
                Filters.gte(DataRawValue.F_TIME, new Date(ctx.getRawFromMs() - lookback)),
                Filters.lt(DataRawValue.F_TIME, new Date(ctx.getFromMs() + DataAggregationClock.MAX_BEHIND_MS)),
                Filters.lt(DataRawValue.F_AGGREGATION_TIME, new Date(ctx.getFromMs()))
        );
        try {
            Document d = rawCollection().find(f).projection(rawProjection()).sort(Sorts.descending(DataRawValue.F_TIME)).limit(1).first();
            return DataRawValue.fromDocument(d);
        } catch (MongoException x) {
            log.warn("[data] Last value of {} before {} can't be read: {}", getCollection().getCollectionName(), label(ctx), x.getClass().getSimpleName());
            return null;
        }
    }

    // ==========================
    // Encryption

    /**
     * Device with its data key, cached for the job (one key load per device)
     * @param cache - cache of the job
     * @param deviceId - device
     * @return the device with its key, null when removed or without key (logged once)
     */
    protected Device keyedDevice(HashMap<String, Optional<Device>> cache, String deviceId) {
        return cache.computeIfAbsent(deviceId, id -> {
            Device d = dataStoreService.getKeyedDevice(id);
            if ( d == null ) log.warn("[data] Encrypted values of device {} not aggregated in {}, device or key missing", id, getCollection().getCollectionName());
            return Optional.ofNullable(d);
        }).orElse(null);
    }

    /**
     * Numeric value of a stored value (raw or aggregated), decrypted when needed
     * @param device - device with its key, needed when encrypted
     * @param stored - value as stored
     * @param encrypted - the value is encrypted
     * @return the number, null when not a number or can't be decrypted
     */
    protected BigDecimal decimal(Device device, Object stored, boolean encrypted) {
        if ( stored == null ) return null;
        if ( !encrypted ) return DataCounterAccumulator.toDecimal(stored);
        if ( device == null ) return null;
        return DataCounterAccumulator.toDecimal(dataStoreService.decryptToString(device, stored));
    }

    /**
     * Result value as stored: encrypted with the device key when the field is encrypted (never stored in clear)
     * @param encryptWith - device with its key, null for a clear field
     * @param value - result (Long, Double), may be null
     * @return the value to store
     * @throws ITParseException - encryption failure
     */
    protected Object protect(Device encryptWith, Object value) throws ITParseException {
        if ( value == null || encryptWith == null ) return value;
        return dataStoreService.encryptScalar(encryptWith, value);
    }

    // ==========================
    // Storage

    /**
     * Store the pending results when the batch is full (or always when forced)
     * @param ctx - job context
     * @param out - pending results, cleared once stored
     * @param force - store even when the batch is not full
     * @return number of values stored
     * @throws ITParseException - store failure
     */
    protected int store(DataAggregationContext ctx, ArrayList<DataAggregatedValue> out, boolean force) throws ITParseException {
        if ( out.isEmpty() || ( !force && out.size() < STORE_BATCH ) ) return 0;
        int n = ctx.getTarget().store(getCollection(), ctx.getPeriod(), out);
        out.clear();
        return n;
    }

    // ==========================
    // Tools

    protected static long asLong(Object o) {
        return ( o instanceof Number n ) ? n.longValue() : 0;
    }

    protected static long asTime(Object o) {
        return ( o instanceof Date d ) ? d.getTime() : 0;
    }

    protected static String key(String deviceId, String name) {
        return deviceId + "\u0000" + name;
    }

    protected static Bson rawProjection() {
        return Projections.include(DataRawValue.F_META, DataRawValue.F_TIME, DataRawValue.F_AGGREGATION_TIME,
                DataRawValue.F_VALUE, DataRawValue.F_ENCRYPTED_VALUE);
    }

    protected static String label(DataAggregationContext ctx) {
        return new Date(ctx.getFromMs()).toInstant().toString();
    }
}
