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
package com.disk91.capture.services;

import com.disk91.capture.api.interfaces.CaptureDeviceStatsResponseItf;
import com.disk91.capture.api.interfaces.CaptureStatsHourResponseItf;
import com.disk91.capture.api.interfaces.CaptureStatsRadioResponseItf;
import com.disk91.capture.config.CaptureConfig;
import com.disk91.capture.services.stats.DeviceStats;
import com.disk91.capture.services.stats.StatsFrame;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.ObjectCache;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.services.DeviceManagementService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

@Service
public class CaptureDeviceStatsService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Collection of the stored pivots
    public static final String PIVOT_COLLECTION = "capture_pivot_raw";
    // Margin added to the raw storage delay (processing queue)
    protected static final long STORE_LAG_MARGIN_MS = 60_000;
    protected static final long ONE_HOUR_MS = 3_600_000L;

    @Autowired
    protected CaptureConfig captureConfig;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DeviceManagementService deviceManagementService;

    protected ObjectCache<String, DeviceStats> statsCache;
    protected final Object cacheLock = new Object();
    protected long bucketMs;
    protected int bucketCount;
    protected long refreshMs;
    protected boolean serviceEnable = false;

    /**
     * Read and verify the configuration, create the statistics cache. An invalid configuration falls back on the
     * default values (24h, 10 minutes, refresh 5 minutes).
     */
    @PostConstruct
    protected void initDeviceStats() {
        int hours = captureConfig.getCaptureStatsWindowHours();
        if ( hours < 1 || hours > 24 ) {
            log.warn("[capture] Invalid statistics window {}h, using 24h", hours);
            hours = 24;
        }
        int minutes = captureConfig.getCaptureStatsBucketMinutes();
        if ( minutes < 1 || minutes > 60 || 60 % minutes != 0 ) {
            log.warn("[capture] Invalid statistics bucket {} minutes (must divide 60), using 10 minutes", minutes);
            minutes = 10;
        }
        this.bucketMs = minutes * 60_000L;
        this.bucketCount = hours * 60 / minutes;
        this.refreshMs = Math.max(0, captureConfig.getCaptureStatsRefreshMinutes()) * 60_000L;

        if ( captureConfig.getCaptureStatsCacheMaxSize() > 0 ) {
            // Entries unused during a full window are useless, they are rebuilt from scratch
            this.statsCache = new ObjectCache<String, DeviceStats>(
                    "CaptureDeviceStatsCache",
                    captureConfig.getCaptureStatsCacheMaxSize(),
                    hours * ONE_HOUR_MS
            ) {
                @Override
                public void onCacheRemoval(String key, DeviceStats obj, boolean batch, boolean last) {
                    // computed values only, nothing to save
                }
                @Override
                public void bulkCacheUpdate(List<DeviceStats> objects) {
                    // computed values only, nothing to save
                }
            };
        }
        this.serviceEnable = true;
        log.info("[capture] Device statistics initialized, {}h by {} minutes, refresh {} minutes", hours, minutes, refreshMs / 60_000);
    }

    @PreDestroy
    protected void destroy() {
        this.serviceEnable = false;
        if ( statsCache != null ) statsCache.deleteCache();
    }

    @Scheduled(fixedRateString = "${capture.stats.cache.log.period:PT24H}", initialDelay = 3_600_000)
    protected void statsCacheStatus() {
        try {
            Duration duration = Duration.parse(captureConfig.getCaptureStatsCacheLogPeriod());
            if ( duration.toMillis() >= Now.ONE_FULL_DAY ) return;
        } catch (Exception ignored) {}
        if ( !serviceEnable || statsCache == null ) return;
        statsCache.log();
    }

    /**
     * Maximum delay between the reception of a frame and its availability in the database: the batch timeout of
     * the asynchronous raw storage plus a margin. The periods covered by this delay are read again at each update.
     * @return the delay in ms
     */
    public long getStoreLagMs() {
        long lag = STORE_LAG_MARGIN_MS;
        if ( !captureConfig.isCaptureRawStoreSync() && captureConfig.isCaptureRawStoreAsync() ) {
            lag += Math.max(0, captureConfig.getCaptureRawStoreAsyncBatchTimeout());
        }
        return lag;
    }

    // ================================================================================================================
    // API
    // ================================================================================================================

    /**
     * Get the statistics of a device over the last hours (24h by default): frames received and lost per hour, radio
     * quality per period (10 minutes by default). The statistics are cached and updated at most every 5 minutes (by
     * default), the update only reads the frames of the periods that can still change.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param req - request for IP tracing
     * @return the statistics
     * @throws ITParseException - when the id is invalid
     * @throws ITRightException - when the requester has no read access to the device
     * @throws ITNotFoundException - when the device does not exist
     */
    public CaptureDeviceStatsResponseItf getDeviceStats(
            String requester,
            boolean isGodAdmin,
            String id,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {
        // Rights decided by the devices module (device read)
        Device d = deviceManagementService.getReadableDevice(requester, isGodAdmin, id);
        return computeStats(d, Now.NowUtcMs());
    }

    /**
     * Get the statistics of a device from the cache, updated when the last update is older than the refresh period.
     * Rights must be verified by the caller (current time given for the functional tests).
     * @param d - device
     * @param nowMs - current time
     * @return the statistics
     */
    public CaptureDeviceStatsResponseItf computeStats(Device d, long nowMs) {
        DeviceStats st = getOrCreateStats(d);
        // Concurrent viewers of the same device wait for one update
        synchronized (st) {
            if ( st.needsRefresh(nowMs, refreshMs) ) refreshStats(st, nowMs);
            return buildResponse(st);
        }
    }

    /**
     * Get the cached statistics object of a device, create it when missing
     * @param d - device
     * @return the statistics object
     */
    protected DeviceStats getOrCreateStats(Device d) {
        if ( statsCache == null ) return newStats(d);
        DeviceStats st = statsCache.get(d.getId());
        if ( st != null ) return st;
        synchronized (cacheLock) {
            st = statsCache.get(d.getId());
            if ( st == null ) {
                st = newStats(d);
                statsCache.put(st, d.getId());
            }
        }
        return st;
    }

    /**
     * Create an empty statistics object, the frame counter of a Sigfox device is a 12 bits sequence number
     * @param d - device
     * @return the statistics object
     */
    protected DeviceStats newStats(Device d) {
        boolean seq12 = false;
        if ( d.getCommunicationIds() != null ) {
            for ( DevAttribute a : d.getCommunicationIds() ) {
                if ( a.getType() != null && a.getType().equalsIgnoreCase("sigfox") ) {
                    seq12 = true;
                    break;
                }
            }
        }
        return new DeviceStats(d.getId(), bucketMs, bucketCount, seq12, captureConfig.getCaptureStatsFcntMaxGap());
    }

    /**
     * Update the statistics: read the frames of the periods that can still change and rebuild them
     * @param st - statistics object, locked by the caller
     * @param nowMs - current time
     */
    protected void refreshStats(DeviceStats st, long nowMs) {
        long start = Now.NowUtcMs();
        long from = st.rebuildFrom(nowMs, getStoreLagMs());
        int max = Math.max(1, captureConfig.getCaptureStatsMaxFrames());

        Query q = new Query(Criteria.where("metadata.deviceId").is(st.getDeviceId()).and("rxTimestampMs").gte(from));
        q.fields().include("rxTimestampMs").include("metadata.frameCounterUp").include("nwkStations.rssi").include("nwkStations.snr");
        // Sort on the indexed field only (no blocking sort), the ties are ordered by frame counter after the read
        q.with(Sort.by(Sort.Direction.ASC, "rxTimestampMs"));
        q.limit(max + 1);

        ArrayList<StatsFrame> frames = new ArrayList<>();
        try ( Stream<Document> docs = mongoTemplate.stream(q, Document.class, PIVOT_COLLECTION) ) {
            docs.forEach(doc -> frames.add(StatsFrame.fromDocument(doc)));
        }
        boolean truncated = frames.size() > max;
        if ( truncated ) {
            frames.subList(max, frames.size()).clear();
            log.warn("[capture] Statistics of device {} truncated to {} frames", st.getDeviceId(), max);
        }
        frames.sort(Comparator.comparingLong(StatsFrame::rxTimestampMs).thenComparingLong(StatsFrame::frameCounter));
        st.apply(nowMs, from, frames, truncated);
        log.debug("[capture] Statistics of device {} updated from {} with {} frames in {}ms", st.getDeviceId(), from, frames.size(), Now.NowUtcMs() - start);
    }

    /**
     * Build the API response from the statistics, for the window of the last update
     * @param st - statistics object, locked by the caller
     * @return the response
     */
    protected CaptureDeviceStatsResponseItf buildResponse(DeviceStats st) {
        long at = st.getComputedAtMs();
        List<DeviceStats.StatsBucket> buckets = st.getWindowBuckets(at);

        CaptureDeviceStatsResponseItf r = new CaptureDeviceStatsResponseItf();
        r.setDeviceId(st.getDeviceId());
        r.setFromMs(buckets.getFirst().getStartMs());
        r.setToMs(at);
        r.setBucketMinutes((int) (st.getBucketMs() / 60_000));
        r.setComputedAtMs(at);
        r.setNextRefreshMs(at + refreshMs);
        r.setTruncated(st.isTruncated());

        long received = 0, lost = 0, stationsSum = 0, radioFrames = 0, noiseCount = 0;
        double noiseSum = 0;
        Integer bestRssi = null, stationsMin = null, stationsMax = null;
        Double bestSnr = null;
        CaptureStatsHourResponseItf hour = null;
        for ( DeviceStats.StatsBucket b : buckets ) {
            // Per period radio quality
            CaptureStatsRadioResponseItf p = new CaptureStatsRadioResponseItf();
            p.setStartMs(b.getStartMs());
            p.setFrames(b.getFrames());
            p.setLost(b.getLost());
            p.setBestRssi(b.getBestRssi());
            p.setBestSnr(b.getBestSnr());
            p.setStationsMin(b.getStationsMin());
            p.setStationsMax(b.getStationsMax());
            p.setStationsAvg(round2(b.getStationsAvg()));
            p.setNoiseFloor(round2(b.getNoiseFloorAvg()));
            r.getRadio().add(p);

            // Per hour counters
            long hs = Math.floorDiv(b.getStartMs(), ONE_HOUR_MS) * ONE_HOUR_MS;
            if ( hour == null || hour.getStartMs() != hs ) {
                hour = new CaptureStatsHourResponseItf();
                hour.setStartMs(hs);
                r.getHours().add(hour);
            }
            hour.setReceived(hour.getReceived() + b.getFrames());
            hour.setLost(hour.getLost() + b.getLost());

            // Period summary
            received += b.getFrames();
            lost += b.getLost();
            if ( b.getRadioFrames() > 0 ) {
                radioFrames += b.getRadioFrames();
                stationsSum += b.getStationsSum();
                if ( bestRssi == null || b.getBestRssi() > bestRssi ) bestRssi = b.getBestRssi();
                if ( b.getBestSnr() != null && ( bestSnr == null || b.getBestSnr() > bestSnr ) ) bestSnr = b.getBestSnr();
                if ( stationsMin == null || b.getStationsMin() < stationsMin ) stationsMin = b.getStationsMin();
                if ( stationsMax == null || b.getStationsMax() > stationsMax ) stationsMax = b.getStationsMax();
            }
            noiseSum += b.getNoiseSum();
            noiseCount += b.getNoiseCount();
        }
        r.setFramesReceived(received);
        r.setFramesLost(lost);
        r.setFramesTheoretical(received + lost);
        r.setBestRssi(bestRssi);
        r.setBestSnr(bestSnr);
        r.setStationsMin(stationsMin);
        r.setStationsMax(stationsMax);
        r.setStationsAvg( radioFrames > 0 ? round2((double) stationsSum / radioFrames) : null );
        r.setNoiseFloor( noiseCount > 0 ? round2(noiseSum / noiseCount) : null );
        return r;
    }

    protected static Double round2(Double v) {
        if ( v == null ) return null;
        return Math.round(v * 100.0) / 100.0;
    }

}
