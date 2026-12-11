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
package com.disk91.capture.services.stats;

import com.disk91.common.tools.CloneableObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Statistics of a device over a sliding window (24h by default) split in buckets (10 minutes by default), kept in
 * cache. Closed buckets are frozen, the buckets that may still receive frames (the current one and the ones covered by
 * the raw storage delay) are rebuilt from the stored pivots at each refresh. Not thread safe: the caller locks the
 * object during a refresh and a read.
 */
public class DeviceStats implements CloneableObject<DeviceStats> {

    // Sigfox sequence numbers are 12 bits and roll over after 4095
    public static final long SEQ12_MODULO = 4096;

    /**
     * Aggregated values of one bucket
     */
    public static class StatsBucket {
        protected long startMs;
        protected int frames;
        protected long lost;
        protected int radioFrames;
        protected Integer bestRssi;
        protected Double bestSnr;
        protected int stationsMin = Integer.MAX_VALUE;
        protected int stationsMax;
        protected long stationsSum;
        protected double noiseSum;
        protected int noiseCount;
        // Frame counter of the last frame of the bucket, -1 without frame
        protected long lastCounter = -1;

        public StatsBucket(long startMs) {
            this.startMs = startMs;
        }

        /**
         * Add a frame to the bucket
         * @param f - frame metrics
         * @param lost - number of frames lost before this one
         */
        protected void add(StatsFrame f, long lost) {
            this.frames++;
            this.lost += lost;
            this.lastCounter = f.frameCounter();
            if ( f.stations() <= 0 || f.bestRssi() == null ) return;
            this.radioFrames++;
            if ( bestRssi == null || f.bestRssi() > bestRssi ) bestRssi = f.bestRssi();
            if ( f.bestSnr() != null && ( bestSnr == null || f.bestSnr() > bestSnr ) ) bestSnr = f.bestSnr();
            stationsMin = Math.min(stationsMin, f.stations());
            stationsMax = Math.max(stationsMax, f.stations());
            stationsSum += f.stations();
            if ( f.noiseFloor() != null ) {
                noiseSum += f.noiseFloor();
                noiseCount++;
            }
        }

        public StatsBucket copy() {
            StatsBucket b = new StatsBucket(startMs);
            b.frames = frames;
            b.lost = lost;
            b.radioFrames = radioFrames;
            b.bestRssi = bestRssi;
            b.bestSnr = bestSnr;
            b.stationsMin = stationsMin;
            b.stationsMax = stationsMax;
            b.stationsSum = stationsSum;
            b.noiseSum = noiseSum;
            b.noiseCount = noiseCount;
            b.lastCounter = lastCounter;
            return b;
        }

        public long getStartMs() { return startMs; }
        public int getFrames() { return frames; }
        public long getLost() { return lost; }
        public int getRadioFrames() { return radioFrames; }
        public Integer getBestRssi() { return bestRssi; }
        public Double getBestSnr() { return bestSnr; }
        public Integer getStationsMin() { return ( radioFrames > 0 ) ? stationsMin : null; }
        public Integer getStationsMax() { return ( radioFrames > 0 ) ? stationsMax : null; }
        public long getStationsSum() { return stationsSum; }
        public double getNoiseSum() { return noiseSum; }
        public int getNoiseCount() { return noiseCount; }
        public Double getStationsAvg() { return ( radioFrames > 0 ) ? (double) stationsSum / radioFrames : null; }
        public Double getNoiseFloorAvg() { return ( noiseCount > 0 ) ? noiseSum / noiseCount : null; }
        public long getLastCounter() { return lastCounter; }
    }

    protected String deviceId;
    protected long bucketMs;
    protected int bucketCount;
    protected boolean seq12;
    protected int maxGap;
    // Last refresh, 0 never computed
    protected long computedAtMs;
    protected boolean truncated;
    protected TreeMap<Long, StatsBucket> buckets = new TreeMap<>();

    /**
     * Create an empty statistics object
     * @param deviceId - device id
     * @param bucketMs - bucket duration in ms
     * @param bucketCount - number of buckets of the window
     * @param seq12 - frame counter is a 12 bits sequence number (Sigfox) with roll over
     * @param maxGap - largest counter gap counted as lost frames, a larger jump is a reset
     */
    public DeviceStats(String deviceId, long bucketMs, int bucketCount, boolean seq12, int maxGap) {
        this.deviceId = deviceId;
        this.bucketMs = bucketMs;
        this.bucketCount = bucketCount;
        this.seq12 = seq12;
        this.maxGap = maxGap;
    }

    /**
     * Number of frames lost between two consecutive frames, from their frame counters.
     * - same counter: retransmission, nothing lost
     * - counter increased by less than maxGap: the missing counters are lost
     * - 12 bits sequence going down: roll over when the gap through 4095 is less than maxGap
     * - otherwise the counter has been reset (join, reboot): the counters before the new value are lost, nothing
     *   is counted when the new value is larger than maxGap
     * @param prev - counter of the previous frame, negative when unknown
     * @param cur - counter of the frame
     * @param seq12 - 12 bits sequence number with roll over
     * @param maxGap - largest gap counted as lost frames
     * @return number of lost frames
     */
    public static long lostBetween(long prev, long cur, boolean seq12, int maxGap) {
        if ( prev < 0 || cur < 0 || cur == prev ) return 0;
        if ( cur > prev ) {
            long gap = cur - prev - 1;
            if ( gap <= maxGap ) return gap;
        } else if ( seq12 ) {
            long gap = cur + SEQ12_MODULO - prev - 1;
            if ( gap >= 0 && gap <= maxGap ) return gap;
        }
        // Counter reset, the frames before the new value were lost
        return ( cur <= maxGap ) ? cur : 0;
    }

    /**
     * Start of the bucket containing a time
     * @param ms - time in ms
     * @return the bucket start in ms
     */
    public long bucketStart(long ms) {
        return Math.floorDiv(ms, bucketMs) * bucketMs;
    }

    /**
     * Start of the window: the oldest bucket kept
     * @param nowMs - current time
     * @return the window start in ms
     */
    public long windowStart(long nowMs) {
        return bucketStart(nowMs) - (bucketCount - 1) * bucketMs;
    }

    /**
     * True when the statistics must be updated
     * @param nowMs - current time
     * @param refreshMs - minimum time between two updates
     * @return true when never computed or the last update is older than refreshMs
     */
    public boolean needsRefresh(long nowMs, long refreshMs) {
        return computedAtMs == 0 || nowMs - computedAtMs >= refreshMs || nowMs < computedAtMs;
    }

    /**
     * Compute from which time the frames must be read again: the whole window the first time, otherwise the bucket
     * that was open at the last update, moved back by the raw storage delay (frames stored late)
     * @param nowMs - current time
     * @param storeLagMs - maximum delay between the reception and the storage of a frame
     * @return the time from which the frames are read
     */
    public long rebuildFrom(long nowMs, long storeLagMs) {
        long ws = windowStart(nowMs);
        if ( computedAtMs == 0 || truncated ) return ws;
        return Math.max(ws, bucketStart(computedAtMs - Math.max(0, storeLagMs)));
    }

    /**
     * Update the statistics: drop the buckets out of the window and the buckets rebuilt, then add the frames read
     * from rebuildFrom
     * @param nowMs - current time
     * @param from - value returned by rebuildFrom
     * @param frames - frames received from "from", sorted by reception time
     * @param truncated - true when the frames have been limited (protection)
     */
    public void apply(long nowMs, long from, Iterable<StatsFrame> frames, boolean truncated) {
        long ws = windowStart(nowMs);
        long current = bucketStart(nowMs);
        buckets.headMap(ws, false).clear();
        buckets.tailMap(from, true).clear();

        // Counter of the last frame before the rebuilt period, to count the losses at the junction
        long prev = -1;
        for ( StatsBucket b : buckets.descendingMap().values() ) {
            if ( b.lastCounter >= 0 ) {
                prev = b.lastCounter;
                break;
            }
        }

        for ( StatsFrame f : frames ) {
            long bs = bucketStart(f.rxTimestampMs());
            if ( bs < from ) continue;
            // A frame dated in the future (clock difference) is counted in the current bucket
            if ( bs > current ) bs = current;
            StatsBucket b = buckets.computeIfAbsent(bs, StatsBucket::new);
            b.add(f, lostBetween(prev, f.frameCounter(), seq12, maxGap));
            prev = f.frameCounter();
        }
        this.truncated = truncated;
        this.computedAtMs = nowMs;
    }

    /**
     * Get a copy of the buckets of the window, oldest first, empty buckets included
     * @param nowMs - current time
     * @return the list of buckets
     */
    public List<StatsBucket> getWindowBuckets(long nowMs) {
        ArrayList<StatsBucket> r = new ArrayList<>(bucketCount);
        long ws = windowStart(nowMs);
        for ( int i = 0 ; i < bucketCount ; i++ ) {
            long s = ws + i * bucketMs;
            StatsBucket b = buckets.get(s);
            r.add( b != null ? b.copy() : new StatsBucket(s) );
        }
        return r;
    }

    @Override
    public DeviceStats clone() {
        DeviceStats d = new DeviceStats(deviceId, bucketMs, bucketCount, seq12, maxGap);
        d.computedAtMs = computedAtMs;
        d.truncated = truncated;
        for ( Map.Entry<Long, StatsBucket> e : buckets.entrySet() ) d.buckets.put(e.getKey(), e.getValue().copy());
        return d;
    }

    // ==========================
    // Getters

    public String getDeviceId() { return deviceId; }
    public long getBucketMs() { return bucketMs; }
    public int getBucketCount() { return bucketCount; }
    public boolean isSeq12() { return seq12; }
    public long getComputedAtMs() { return computedAtMs; }
    public boolean isTruncated() { return truncated; }

}
