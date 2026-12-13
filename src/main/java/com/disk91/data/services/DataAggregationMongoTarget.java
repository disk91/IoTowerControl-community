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

import com.disk91.common.config.CommonConfig;
import com.disk91.common.pdb.entities.Param;
import com.disk91.common.pdb.repositories.ParamRepository;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.Data;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.*;
import com.disk91.data.mdb.entities.DataRawValue;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.MongoCommandException;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Aggregated values stored in MongoDB time series collections, one per collection and period type:
 * data_hour_<suffix> / data_day_<suffix> (suffix of data_raw_<suffix>). Document: { time (start of the period,
 * aggregation time), meta { deviceId, name }, <aggregation results> }, same index and shard key as the non aggregated
 * data { meta.deviceId, meta.name, time }.
 */
@Service
public class DataAggregationMongoTarget implements DataAggregationTarget {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Version of the shard configuration of the aggregated collections
    protected static final long SHARD_VERSION = 2;
    protected static final String SHARD_PARAM = "data.aggr.shard.init";
    protected static final String INDEX_DEV_NAME_TIME = "data_aggr_dev_name_time";

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected ParamRepository paramRepository;

    @Override
    public DataAggregationTargetType getType() {
        return DataAggregationTargetType.MONGO;
    }

    /**
     * Name of the collection of the aggregated values
     * @param collection - non aggregated data collection
     * @param period - period type
     * @return data_hour_<suffix> or data_day_<suffix>
     */
    public static String getCollectionName(DataCollection collection, DataAggregationPeriod period) {
        String suffix = collection.getCollectionName().replaceFirst("^data_raw_", "");
        return "data_" + period.getValue() + "_" + suffix;
    }

    /**
     * Create the time series collections, their index and shard them (once)
     */
    @Override
    public void init() {
        MongoDatabase db = mongoTemplate.getDb();
        for ( DataAggregationPeriod p : DataAggregationPeriod.values() ) {
            int hours = ( p == DataAggregationPeriod.HOUR ) ? dataConfig.getDataAggrHourBucketSpanHours() : dataConfig.getDataAggrDayBucketSpanHours();
            long span = Math.min(Math.max(hours, 1), 8760) * 3600L;
            for ( DataCollection c : DataCollection.values() ) {
                String name = getCollectionName(c, p);
                try {
                    Document info = db.listCollections().filter(new Document("name", name)).first();
                    if ( info == null ) {
                        db.runCommand(new Document("create", name)
                                .append("timeseries", new Document("timeField", DataRawValue.F_TIME)
                                        .append("metaField", DataRawValue.F_META)
                                        .append("bucketMaxSpanSeconds", span)
                                        .append("bucketRoundingSeconds", span)));
                        log.info("[data] Aggregated time series collection {} created (bucket {}h)", name, span / 3600);
                    } else if ( !"timeseries".equals(info.getString("type")) ) {
                        log.error("[data] Collection {} is not a time series, the aggregated values can't be stored", name);
                        continue;
                    }
                    mongoTemplate.indexOps(name).createIndex(new CompoundIndexDefinition(Data.devNameTimeKey()).named(INDEX_DEV_NAME_TIME));
                } catch (Exception e) {
                    log.error("[data] Error while initializing the aggregated collection {}: {}", name, e.getMessage());
                }
            }
        }
        initShards();
    }

    /**
     * Shard the aggregated collections on { meta.deviceId, meta.name, time }, done once (parameter data.aggr.shard.init)
     */
    protected void initShards() {
        if ( !commonConfig.isMongoShardingEnabled() ) return;
        Param p = paramRepository.findByParamKey(SHARD_PARAM);
        if ( p == null ) {
            p = new Param();
            p.setParamKey(SHARD_PARAM);
            p.setLongValue(0);
        }
        if ( p.getLongValue() >= SHARD_VERSION ) return;
        try {
            MongoDatabase adminDB = mongoTemplate.getMongoDatabaseFactory().getMongoDatabase("admin");
            boolean allDone = true;
            for ( DataAggregationPeriod per : DataAggregationPeriod.values() ) {
                for ( DataCollection c : DataCollection.values() ) {
                    // One collection at a time: a new collection is sharded even when the others already are
                    String name = getCollectionName(c, per);
                    try {
                        adminDB.runCommand(new Document("shardCollection", commonConfig.getMongoDatabase() + "." + name)
                                .append("key", Data.devNameTimeKey()));
                    } catch (MongoCommandException x) {
                        // AlreadyInitialized: sharded by a previous version
                        if ( x.getErrorCode() != 23 ) {
                            log.error("[data] Aggregated collection {} can't be sharded: {}", name, x.getErrorCodeName());
                            allDone = false;
                        }
                    }
                }
            }
            if ( !allDone ) return;
            p.setLongValue(SHARD_VERSION);
            paramRepository.save(p);
            log.info("[data] Aggregated collections sharded, version is Now {}", SHARD_VERSION);
        } catch (Exception e) {
            log.error("[data] Error while sharding the aggregated collections {}", e.getMessage());
        }
    }

    @Override
    public long deletePeriod(DataCollection collection, DataAggregationPeriod period, long fromMs, long toMs) throws ITParseException {
        try {
            MongoCollection<Document> mc = mongoTemplate.getCollection(getCollectionName(collection, period));
            return mc.deleteMany(Filters.and(Filters.gte(DataRawValue.F_TIME, new Date(fromMs)), Filters.lt(DataRawValue.F_TIME, new Date(toMs)))).getDeletedCount();
        } catch (Exception x) {
            log.error("[data] Aggregated values of {} {} can't be removed: {}", period.getValue(), collection.getCollectionName(), x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-target-delete-failed");
        }
    }

    @Override
    public int store(DataCollection collection, DataAggregationPeriod period, List<DataAggregatedValue> values) throws ITParseException {
        if ( values == null || values.isEmpty() ) return 0;
        ArrayList<Document> docs = new ArrayList<>(values.size());
        for ( DataAggregatedValue v : values ) {
            if ( v == null || v.getDeviceId() == null || v.getName() == null ) throw new ITParseException("data-aggr-value-invalid");
            Document d = new Document(DataRawValue.F_TIME, new Date(v.getTimeMs()))
                    .append(DataRawValue.F_META, new Document(DataRawValue.F_DEVICE_ID, v.getDeviceId()).append(DataRawValue.F_NAME, v.getName()));
            for ( Map.Entry<String, Object> e : v.getValues().entrySet() ) {
                // The time and meta fields can't be overwritten by a result
                if ( DataRawValue.F_TIME.equals(e.getKey()) || DataRawValue.F_META.equals(e.getKey()) || "_id".equals(e.getKey()) ) {
                    throw new ITParseException("data-aggr-value-invalid");
                }
                d.append(e.getKey(), e.getValue());
            }
            docs.add(d);
        }
        try {
            mongoTemplate.getCollection(getCollectionName(collection, period)).insertMany(docs);
            return docs.size();
        } catch (Exception x) {
            log.error("[data] Aggregated values of {} {} can't be stored: {}", period.getValue(), collection.getCollectionName(), x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-target-store-failed");
        }
    }

    /**
     * Convert a stored aggregated document into a value
     * @param d - document of an aggregated collection
     * @return the value, null when the document has no time or meta
     */
    public static DataAggregatedValue toValue(Document d) {
        Document meta = d.get(DataRawValue.F_META, Document.class);
        Date t = d.getDate(DataRawValue.F_TIME);
        if ( meta == null || t == null ) return null;
        DataAggregatedValue v = DataAggregatedValue.of(meta.getString(DataRawValue.F_DEVICE_ID), meta.getString(DataRawValue.F_NAME), t.getTime());
        for ( Map.Entry<String, Object> e : d.entrySet() ) {
            String k = e.getKey();
            if ( "_id".equals(k) || DataRawValue.F_TIME.equals(k) || DataRawValue.F_META.equals(k) ) continue;
            v.with(k, e.getValue());
        }
        return v;
    }

    @Override
    public void forEach(DataCollection collection, DataAggregationPeriod period, long fromMs, long toMs, Consumer<DataAggregatedValue> consumer) throws ITParseException {
        try ( MongoCursor<Document> cur = mongoTemplate.getCollection(getCollectionName(collection, period))
                .find(Filters.and(Filters.gte(DataRawValue.F_TIME, new Date(fromMs)), Filters.lt(DataRawValue.F_TIME, new Date(toMs))))
                .batchSize(1000)
                .iterator() ) {
            while ( cur.hasNext() ) {
                DataAggregatedValue v = toValue(cur.next());
                if ( v != null ) consumer.accept(v);
            }
        } catch (Exception x) {
            log.error("[data] Aggregated values of {} {} can't be read: {}", period.getValue(), collection.getCollectionName(), x.getClass().getSimpleName());
            throw new ITParseException("data-aggr-target-read-failed");
        }
    }
}
