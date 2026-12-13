/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2025.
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
package com.disk91.data;

import com.disk91.capture.drivers.standard.DefaultProcessorForPivot;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.pdb.entities.Param;
import com.disk91.common.pdb.repositories.ParamRepository;
import com.disk91.common.tools.Now;
import com.disk91.data.config.DataConfig;
import com.disk91.data.interfaces.DataCollection;
import com.disk91.data.mdb.entities.DataRawValue;
import com.disk91.data.services.DataDecodedProcessor;
import com.mongodb.MongoCommandException;
import com.mongodb.client.MongoDatabase;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.CompoundIndexDefinition;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.stereotype.Component;

@Component
public class Data {

    /**
     * This class init the Data specific components
     *
     */

    protected Logger log = LoggerFactory.getLogger(this.getClass());

    // Version of the shard configuration of the data collections (2: time series, { meta.deviceId, meta.name, time })
    protected static final long SHARD_VERSION = 3;

    // Name of the index of the data collections, also used as shard key
    protected static final String INDEX_DEV_NAME_TIME = "data_dev_name_time";

    @Autowired
    protected ParamRepository paramRepository;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected DataConfig dataConfig;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DataDecodedProcessor dataDecodedProcessor;

    @PostConstruct
    void initDataModule() {
        // Init the Data Module
        log.info("[data] Data is starting");
        initCollections();
        initIndexes();
        initShards();

        // First processor of the pivot chain, other processors can replace or extend it
        DefaultProcessorForPivot.addProcessor(DataDecodedProcessor.PROCESSOR_ID, dataDecodedProcessor::process);
    }

    @PreDestroy
    void stopDataModule() {
        DefaultProcessorForPivot.removeProcessor(DataDecodedProcessor.PROCESSOR_ID);
    }

    /**
     * Create the non aggregated data collections as time series collections (time field "time", meta field "meta")
     * and apply the retention and the bucket span of the configuration to the existing ones. A collection with the
     * same name that is not a time series (first data model) is renamed with the suffix _legacy_<time>, its data is
     * kept but no longer used.
     */
    protected void initCollections() {
        MongoDatabase db = mongoTemplate.getDb();
        long span = Math.min(Math.max(dataConfig.getDataRawBucketSpanHours(), 1), 8760) * 3600L;
        long retention = Math.max(dataConfig.getDataRawRetentionDays(), 0) * 86_400L;
        for ( DataCollection c : DataCollection.values() ) {
            String name = c.getCollectionName();
            try {
                Document info = db.listCollections().filter(new Document("name", name)).first();
                if ( info != null && !"timeseries".equals(info.getString("type")) ) {
                    String legacy = name + "_legacy_" + Now.NowUtcMs();
                    mongoTemplate.getMongoDatabaseFactory().getMongoDatabase("admin").runCommand(
                            new Document("renameCollection", commonConfig.getMongoDatabase() + "." + name)
                                    .append("to", commonConfig.getMongoDatabase() + "." + legacy));
                    log.warn("[data] Collection {} is not a time series, renamed {}", name, legacy);
                    info = null;
                }
                if ( info == null ) {
                    Document create = new Document("create", name)
                            .append("timeseries", new Document("timeField", DataRawValue.F_TIME)
                                    .append("metaField", DataRawValue.F_META)
                                    .append("bucketMaxSpanSeconds", span)
                                    .append("bucketRoundingSeconds", span));
                    if ( retention > 0 ) create.append("expireAfterSeconds", retention);
                    db.runCommand(create);
                    log.info("[data] Time series collection {} created (bucket {}h, retention {})", name, span / 3600, retentionLabel(retention));
                    continue;
                }
                updateCollection(db, name, info, span, retention);
            } catch (Exception e) {
                log.error("[data] Error while initializing the collection {}: {}", name, e.getMessage());
            }
        }
    }

    /**
     * Apply the configuration changes to an existing time series collection: the retention, and the bucket span that
     * can only be increased
     * @param db - database
     * @param name - collection name
     * @param info - collection description (listCollections)
     * @param span - expected bucket span (s)
     * @param retention - expected retention (s), 0 for none
     */
    protected void updateCollection(MongoDatabase db, String name, Document info, long span, long retention) {
        Document options = info.get("options", Document.class);
        if ( options == null ) return;

        Object exp = options.get("expireAfterSeconds");
        long current = ( exp instanceof Number n ) ? n.longValue() : 0;
        if ( current != retention ) {
            db.runCommand(new Document("collMod", name).append("expireAfterSeconds", ( retention > 0 ) ? retention : "off"));
            log.info("[data] Retention of {} changed to {}", name, retentionLabel(retention));
        }

        Document ts = options.get("timeseries", Document.class);
        Object max = ( ts != null ) ? ts.get("bucketMaxSpanSeconds") : null;
        long currentSpan = ( max instanceof Number n ) ? n.longValue() : 0;
        if ( currentSpan > 0 && span > currentSpan ) {
            db.runCommand(new Document("collMod", name).append("timeseries",
                    new Document("bucketMaxSpanSeconds", span).append("bucketRoundingSeconds", span)));
            log.info("[data] Bucket span of {} increased to {}h", name, span / 3600);
        } else if ( span < currentSpan ) {
            log.warn("[data] Bucket span of {} can't be reduced ({}h kept)", name, currentSpan / 3600);
        }
    }

    /**
     * Readable retention for the logs
     * @param retention - retention in seconds, 0 for none
     * @return "<n>d", or "none (kept forever)"
     */
    protected static String retentionLabel(long retention) {
        return ( retention > 0 ) ? ( retention / 86_400 ) + "d" : "none (kept forever)";
    }

    /**
     * Shard the non aggregated data collections on { meta.deviceId, meta.name, time } (range): the values of a field
     * of a device stay on the same shard over a period. Done once, the version is kept in the parameter
     * data.shard.init, a failure is retried at the next start
     */
    /**
     * Shard a collection on { meta.deviceId, meta.name, time }, a collection already sharded is accepted
     * @param adminDB - admin database
     * @param name - collection name
     * @return true when the collection is sharded
     */
    protected boolean shardCollection(MongoDatabase adminDB, String name) {
        try {
            adminDB.runCommand(new Document("shardCollection", commonConfig.getMongoDatabase() + "." + name).append("key", devNameTimeKey()));
            return true;
        } catch (MongoCommandException x) {
            // AlreadyInitialized: sharded by a previous version
            if ( x.getErrorCode() == 23 ) return true;
            log.error("[data] Collection {} can't be sharded: {}", name, x.getErrorCodeName());
            return false;
        }
    }

    protected void initShards() {
        Param p = paramRepository.findByParamKey("data.shard.init");
        if ( p == null ) {
            p = new Param();
            p.setParamKey("data.shard.init");
            p.setLongValue(0);
            paramRepository.save(p);
        }
        if ( p.getLongValue() >= SHARD_VERSION || !commonConfig.isMongoShardingEnabled() ) return;
        try {
            log.info("[data] Init shard for Data Module");
            MongoDatabase adminDB = mongoTemplate.getMongoDatabaseFactory().getMongoDatabase("admin");
            boolean allDone = true;
            for ( DataCollection c : DataCollection.values() ) {
                // One collection at a time: a new collection is sharded even when the others already are
                allDone &= shardCollection(adminDB, c.getCollectionName());
            }
            if ( !allDone ) return;
            p.setLongValue(SHARD_VERSION);
            paramRepository.save(p);
            log.info("[data] Mongo shard configuration OK, version is Now {}", SHARD_VERSION);
        } catch (Exception e) {
            log.error("[data] Error while initializing shard for Data Module {}", e.getMessage());
        }
    }

    /**
     * Create the index { meta.deviceId, meta.name, time } of the non aggregated data collections (no effect when it
     * exists): values of fields of a device over a period (API), also the shard key. The time series collections
     * index their buckets, not the values: the index stays small. MongoDB also creates { meta, time }. The
     * aggregation jobs search the aggregation time with a time window ([-14h, +12h] around the local period) and
     * the min / max of the aggregation time kept by each bucket, no index is needed.
     */
    protected void initIndexes() {
        for ( DataCollection c : DataCollection.values() ) {
            try {
                IndexOperations io = mongoTemplate.indexOps(c.getCollectionName());
                io.createIndex(new CompoundIndexDefinition(devNameTimeKey()).named(INDEX_DEV_NAME_TIME));
            } catch (Exception e) {
                log.error("[data] Error while creating the indexes of {}: {}", c.getCollectionName(), e.getMessage());
            }
        }
    }

    /**
     * Key { meta.deviceId, meta.name, time } of the index and of the shard
     * @return the key
     */
    public static Document devNameTimeKey() {
        return new Document(DataRawValue.F_META_DEVICE_ID, 1).append(DataRawValue.F_META_NAME, 1).append(DataRawValue.F_TIME, 1);
    }

}
