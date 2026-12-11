/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2024.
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

package com.disk91.capture.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource(value = {"file:configuration/capture.properties"}, ignoreResourceNotFound = true)
public class CaptureConfig {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // ----------------------------------------------
    // Ingestion config
    // ----------------------------------------------
    @Value("${capture.raw.store.sync:true}")
    protected boolean captureRawStoreSync;
    public boolean isCaptureRawStoreSync() {
        return captureRawStoreSync;
    }

    @Value("${capture.raw.store.async:true}")
    protected boolean captureRawStoreAsync;
    public boolean isCaptureRawStoreAsync() {
        return captureRawStoreAsync;
    }

    @Value("${capture.raw.store.async.batch.size:100}")
    protected int captureRawStoreAsyncBatchSize;
    public int getCaptureRawStoreAsyncBatchSize() {
        return captureRawStoreAsyncBatchSize;
    }

    @Value("${capture.raw.store.async.batch.timeout:60000}")
    protected int captureRawStoreAsyncBatchTimeout;
    public int getCaptureRawStoreAsyncBatchTimeout() {
        return captureRawStoreAsyncBatchTimeout;
    }

    @Value("${capture.processor.threads.count:1}")
    protected int captureProcessorThreadsCount;
    public int getCaptureProcessorThreadsCount() {
        return captureProcessorThreadsCount;
    }

    @Value("${capture.async.queue.warning.threshold:2000}")
    protected int captureAsyncQueueWarningThreshold;
    public int getCaptureAsyncQueueWarningThreshold() {
        return captureAsyncQueueWarningThreshold;
    }

    @Value("${capture.async.queue.max.size:5000}")
    protected int captureAsyncQueueMaxSize;
    public int getCaptureAsyncQueueMaxSize() {
        return captureAsyncQueueMaxSize;
    }

    @Value(("${capture.dataprocessor.class:com.disk91.capture.drivers.standard.DefaultProcessorForPivot}"))
    protected String captureDataProcessorClass;
    public String getCaptureDataProcessorClass() {
        return captureDataProcessorClass;
    }

    // ----------------------------------------------
    // Common setup
    // ----------------------------------------------

    // Service Id used for multi-instance environment, must be different for every instances
    @Value("${common.service.id:83DZqvwbXzmtllVq}")
    protected String commonServiceId;
    public String getCommonServiceId() {
        return (commonServiceId.isEmpty())?"83DZqvwbXzmtllVq":commonServiceId;
    }

    // Select the medium to be used for the intracom service communication
    @Value("${capture.intracom.medium:db}")
    protected String captureIntracomMedium;
    public String getCaptureIntracomMedium() {
        return captureIntracomMedium;
    }


    // --------------------------------------------
    // Capture Endpoint Cache
    // --------------------------------------------

    @Value("${capture.endpoint.cache.max.size:500}")
    protected int captureEndpointCacheMaxSize;
    public int getCaptureEndpointCacheMaxSize() {
        return captureEndpointCacheMaxSize;
    }

    @Value("${capture.endpoint.cache.expiration_s:0}")
    protected int captureEndpointCacheExpiration;
    public int getCaptureEndpointCacheExpiration() {
        return captureEndpointCacheExpiration;
    }

    @Value("${capture.endpoint.cache.log.period:PT24H}")
    protected String captureEndpointCacheLogPeriod;
    public String getCaptureEndpointCacheLogPeriod() {
        return captureEndpointCacheLogPeriod;
    }

    // -----------------------------------------
    // ProtocolIds
    // -----------------------------------------

    @Value("${capture.protocol.ids.resync.max.rate:0.16}")
    protected float captureProtocolIdsResyncMaxRate;
    public float getCaptureProtocolIdsResyncMaxRate() {
        return captureProtocolIdsResyncMaxRate;
    }

    @Value("${capture.protocol.ids.recheck.rate.days:15}")
    protected int captureProtocolIdsRecheckRateDays;
    public int getCaptureProtocolIdsRecheckRateDays() {
        return captureProtocolIdsRecheckRateDays;
    }

    // -----------------------------------------
    // Ingester & Drivers parameters
    // -----------------------------------------

    @Value("${capture.ingest.meta.update.period.min:60}")
    protected int captureIngestMetaUpdatePeriodMin;
    public int getCaptureIngestMetaUpdatePeriodMin() {
        return captureIngestMetaUpdatePeriodMin;
    }

    // -----------------------------------------
    // Device statistics
    // -----------------------------------------

    @Value("${capture.stats.window.hours:24}")
    protected int captureStatsWindowHours;
    public int getCaptureStatsWindowHours() {
        return captureStatsWindowHours;
    }

    @Value("${capture.stats.bucket.minutes:10}")
    protected int captureStatsBucketMinutes;
    public int getCaptureStatsBucketMinutes() {
        return captureStatsBucketMinutes;
    }

    @Value("${capture.stats.refresh.minutes:5}")
    protected int captureStatsRefreshMinutes;
    public int getCaptureStatsRefreshMinutes() {
        return captureStatsRefreshMinutes;
    }

    @Value("${capture.stats.cache.max.size:500}")
    protected int captureStatsCacheMaxSize;
    public int getCaptureStatsCacheMaxSize() {
        return captureStatsCacheMaxSize;
    }

    @Value("${capture.stats.cache.log.period:PT24H}")
    protected String captureStatsCacheLogPeriod;
    public String getCaptureStatsCacheLogPeriod() {
        return captureStatsCacheLogPeriod;
    }

    @Value("${capture.stats.max.frames:50000}")
    protected int captureStatsMaxFrames;
    public int getCaptureStatsMaxFrames() {
        return captureStatsMaxFrames;
    }

    @Value("${capture.stats.fcnt.max.gap:1000}")
    protected int captureStatsFcntMaxGap;
    public int getCaptureStatsFcntMaxGap() {
        return captureStatsFcntMaxGap;
    }

    // -----------------------------------------
    // Device real time frames (SSE)
    // -----------------------------------------

    @Value("${capture.live.poll.ms:5000}")
    protected long captureLivePollMs;
    public long getCaptureLivePollMs() {
        return captureLivePollMs;
    }

    @Value("${capture.live.max.duration.s:1800}")
    protected int captureLiveMaxDurationS;
    public int getCaptureLiveMaxDurationS() {
        return captureLiveMaxDurationS;
    }

    @Value("${capture.live.max.per.user:3}")
    protected int captureLiveMaxPerUser;
    public int getCaptureLiveMaxPerUser() {
        return captureLiveMaxPerUser;
    }

    @Value("${capture.live.max.total:500}")
    protected int captureLiveMaxTotal;
    public int getCaptureLiveMaxTotal() {
        return captureLiveMaxTotal;
    }

    @Value("${capture.live.initial.frames:20}")
    protected int captureLiveInitialFrames;
    public int getCaptureLiveInitialFrames() {
        return captureLiveInitialFrames;
    }

    @Value("${capture.live.ping.s:25}")
    protected int captureLivePingS;
    public int getCaptureLivePingS() {
        return captureLivePingS;
    }

}
