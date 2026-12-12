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
package com.disk91.iot.capture;

import com.disk91.capture.api.interfaces.CaptureLiveFrameResponseItf;
import com.disk91.capture.services.CaptureDeviceLiveService;
import com.disk91.capture.services.stats.DeviceStats;
import com.disk91.capture.services.stats.StatsFrame;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class CaptureDeviceStatsTests {

    static final long MIN = 60_000L;
    static final long BUCKET = 10 * MIN;
    // A time aligned on an hour, 2026-12-10 12:00 UTC
    static final long T0 = 1_796_904_000_000L;

    static StatsFrame frame(long rx, long counter) {
        return new StatsFrame(rx, counter, 0, null, null, null);
    }

    static StatsFrame radio(long rx, long counter, int stations, int rssi, double snr, double noise) {
        return new StatsFrame(rx, counter, stations, rssi, snr, noise);
    }

    @Test
    public void testLostBetween() {
        // Nothing known, same counter (retransmission)
        assertEquals(0, DeviceStats.lostBetween(-1, 5));
        assertEquals(0, DeviceStats.lostBetween(5, -1));
        assertEquals(0, DeviceStats.lostBetween(5, 5));
        // Consecutive and gaps, many frames may be lost
        assertEquals(0, DeviceStats.lostBetween(1, 2));
        assertEquals(1, DeviceStats.lostBetween(1, 3));
        assertEquals(1000, DeviceStats.lostBetween(0, 1001));
        assertEquals(49_998, DeviceStats.lostBetween(1, 50_000));
        // Counter going down whatever its size (12 / 16 / 32 bits): roll over or reset, first frame of a new
        // sequence, the previous counters are not lost
        assertEquals(0, DeviceStats.lostBetween(4095, 0));
        assertEquals(0, DeviceStats.lostBetween(4094, 1));
        assertEquals(0, DeviceStats.lostBetween(65_535, 3));
        assertEquals(0, DeviceStats.lostBetween(4_294_967_295L, 0));
        assertEquals(0, DeviceStats.lostBetween(250, 3));
        assertEquals(0, DeviceStats.lostBetween(10_000, 500));
    }

    @Test
    public void testBucketsAndWindow() {
        DeviceStats st = new DeviceStats("d", BUCKET, 144);
        long now = T0 + 25 * MIN;
        assertEquals(T0 + 20 * MIN, st.bucketStart(now));
        assertEquals(T0 + 20 * MIN - 143 * BUCKET, st.windowStart(now));
        assertTrue(st.needsRefresh(now, 5 * MIN));
        assertEquals(st.windowStart(now), st.rebuildFrom(now, 2 * MIN));

        ArrayList<StatsFrame> f = new ArrayList<>();
        f.add(frame(st.windowStart(now) - MIN, 1));      // out of the window
        f.add(frame(T0 + 1 * MIN, 10));
        f.add(frame(T0 + 2 * MIN, 11));
        f.add(frame(T0 + 3 * MIN, 14));                 // 12, 13 lost
        f.add(frame(T0 + 21 * MIN, 15));
        f.add(frame(now + 2 * MIN, 16));                // future: current bucket
        st.apply(now, st.rebuildFrom(now, 2 * MIN), f, false);

        List<DeviceStats.StatsBucket> b = st.getWindowBuckets(now);
        assertEquals(144, b.size());
        DeviceStats.StatsBucket b0 = b.get(141);
        assertEquals(T0, b0.getStartMs());
        assertEquals(3, b0.getFrames());
        assertEquals(2, b0.getLost());
        assertEquals(14, b0.getLastCounter());
        assertEquals(0, b.get(142).getFrames());
        assertEquals(2, b.get(143).getFrames());
        assertEquals(0, b.get(143).getLost());
        assertFalse(st.needsRefresh(now + 4 * MIN, 5 * MIN));
        assertTrue(st.needsRefresh(now + 5 * MIN, 5 * MIN));
    }

    @Test
    public void testIncrementalRefresh() {
        DeviceStats st = new DeviceStats("d", BUCKET, 144);
        long now = T0 + 25 * MIN;
        ArrayList<StatsFrame> f = new ArrayList<>();
        f.add(frame(T0 + 1 * MIN, 10));
        f.add(frame(T0 + 21 * MIN, 11));
        st.apply(now, st.rebuildFrom(now, 2 * MIN), f, false);

        // 10 minutes later: the bucket open at the last update (T0+20) is rebuilt, the T0 bucket is kept
        long now2 = now + 10 * MIN;
        long from = st.rebuildFrom(now2, 2 * MIN);
        assertEquals(T0 + 20 * MIN, from);
        ArrayList<StatsFrame> f2 = new ArrayList<>();
        f2.add(frame(T0 + 21 * MIN, 11));
        f2.add(frame(T0 + 24 * MIN, 12));               // stored late
        f2.add(frame(T0 + 31 * MIN, 15));               // 13, 14 lost
        st.apply(now2, from, f2, false);
        List<DeviceStats.StatsBucket> b = st.getWindowBuckets(now2);
        assertEquals(T0 + 30 * MIN, b.get(143).getStartMs());
        assertEquals(1, b.get(141 - 1).getFrames());      // T0 bucket unchanged
        assertEquals(2, b.get(142).getFrames());
        assertEquals(0, b.get(142).getLost());          // junction with the previous bucket counter (10 -> 11)
        assertEquals(1, b.get(143).getFrames());
        assertEquals(2, b.get(143).getLost());

        // The storage delay moves the rebuild one bucket back
        assertEquals(T0 + 20 * MIN, st.rebuildFrom(now2 + 5 * MIN, 6 * MIN));

        // 25 hours later everything is out of the window: full rebuild, old buckets dropped
        long later = now2 + 25 * 60 * MIN;
        assertEquals(st.windowStart(later), st.rebuildFrom(later, 2 * MIN));
        st.apply(later, st.rebuildFrom(later, 2 * MIN), new ArrayList<>(), false);
        assertTrue(st.getWindowBuckets(later).stream().allMatch(x -> x.getFrames() == 0));

        // A truncated computation is fully rebuilt next time
        st.apply(later, st.rebuildFrom(later, 2 * MIN), new ArrayList<>(), true);
        assertEquals(st.windowStart(later + 6 * MIN), st.rebuildFrom(later + 6 * MIN, 2 * MIN));
    }

    @Test
    public void testUnknownCounterAndReset() {
        DeviceStats st = new DeviceStats("d", BUCKET, 6);
        // Computed when the next bucket opens: the T0 bucket is closed and kept at the next refresh
        long now = T0 + 10 * MIN;
        ArrayList<StatsFrame> f = new ArrayList<>();
        f.add(frame(T0, 350));
        f.add(frame(T0 + MIN, -1));                     // frame without counter: no loss, sequence kept
        f.add(frame(T0 + 2 * MIN, 352));                // 351 lost
        f.add(frame(T0 + 3 * MIN, 0));                  // new session: nothing lost
        f.add(frame(T0 + 4 * MIN, -1));
        st.apply(now, st.rebuildFrom(now, 0), f, false);
        DeviceStats.StatsBucket b = st.getWindowBuckets(now).get(4);
        assertEquals(T0, b.getStartMs());
        assertEquals(5, b.getFrames());
        assertEquals(1, b.getLost());
        assertEquals(0, b.getLastCounter());            // last known counter, not hidden by the unknown one

        // Next bucket: compared with the last known counter (0 -> 2: 1 lost)
        long now2 = T0 + 15 * MIN;
        ArrayList<StatsFrame> f2 = new ArrayList<>();
        f2.add(frame(T0 + 11 * MIN, 2));
        st.apply(now2, st.rebuildFrom(now2, 0), f2, false);
        assertEquals(1, st.getWindowBuckets(now2).getLast().getLost());
    }

    @Test
    public void testRadioAggregation() {
        DeviceStats st = new DeviceStats("d", BUCKET, 6);
        long now = T0 + 5 * MIN;
        ArrayList<StatsFrame> f = new ArrayList<>();
        f.add(radio(T0 + MIN, 1, 2, -110, 2.0, -112.0));
        f.add(radio(T0 + 2 * MIN, 2, 4, -95, 8.5, -103.5));
        f.add(frame(T0 + 3 * MIN, 3));                  // no station
        st.apply(now, st.rebuildFrom(now, 0), f, false);
        DeviceStats.StatsBucket b = st.getWindowBuckets(now).getLast();
        assertEquals(3, b.getFrames());
        assertEquals(2, b.getRadioFrames());
        assertEquals(-95, b.getBestRssi());
        assertEquals(8.5, b.getBestSnr());
        assertEquals(2, b.getStationsMin());
        assertEquals(4, b.getStationsMax());
        assertEquals(3.0, b.getStationsAvg());
        assertEquals(-107.75, b.getNoiseFloorAvg());
        // Empty bucket: no radio value
        DeviceStats.StatsBucket e = st.getWindowBuckets(now).getFirst();
        assertNull(e.getBestRssi());
        assertNull(e.getStationsMin());
        assertNull(e.getStationsAvg());
        assertNull(e.getNoiseFloorAvg());
        // The cache copy is independent
        DeviceStats c = st.clone();
        assertEquals(3, c.getWindowBuckets(now).getLast().getFrames());
    }

    @Test
    public void testFrameFromDocument() {
        Document d = new Document("rxTimestampMs", T0)
                .append("metadata", new Document("frameCounterUp", 42))
                .append("nwkStations", List.of(
                        new Document("rssi", -100).append("snr", 9.0),
                        new Document("rssi", -90).append("snr", 3.5),
                        new Document("rssi", -120).append("snr", -5.0)
                ));
        StatsFrame f = StatsFrame.fromDocument(d);
        assertEquals(T0, f.rxTimestampMs());
        assertEquals(42, f.frameCounter());
        assertEquals(3, f.stations());
        assertEquals(-90, f.bestRssi());
        assertEquals(9.0, f.bestSnr());
        // Noise floor from the station with the best RSSI: -90 - 3.5
        assertEquals(-93.5, f.noiseFloor());

        StatsFrame empty = StatsFrame.fromDocument(new Document("rxTimestampMs", T0));
        assertEquals(-1, empty.frameCounter());         // unknown counter, never 0
        assertEquals(0, empty.stations());
        assertNull(empty.bestRssi());
        assertNull(empty.noiseFloor());
    }

    @Test
    public void testLiveFrame() {
        ObjectId id = new ObjectId();
        Document d = new Document("_id", id)
                .append("rxTimestampMs", T0)
                .append("payloadSize", 12)
                .append("nwkStatus", "NWK_STATUS_SUCCESS")
                .append("status", "CAP_STATUS_SUCCESS")
                .append("metadata", new Document("nwkTimestamp", T0 - 150).append("frameCounterUp", 153).append("framePort", 2))
                .append("nwkStations", List.of(
                        new Document("rssi", -90).append("snr", 3.5),
                        new Document("rssi", -100).append("snr", 9.0)
                ));
        CaptureLiveFrameResponseItf f = CaptureDeviceLiveService.toLiveFrame(d);
        assertEquals(id.toHexString(), f.getId());
        assertEquals(T0, f.getRxTimestampMs());
        assertEquals(T0 - 150, f.getNwkTimestamp());
        assertEquals(12, f.getPayloadSize());
        assertEquals("NWK_STATUS_SUCCESS", f.getNwkStatus());
        assertEquals("CAP_STATUS_SUCCESS", f.getStatus());
        assertEquals(153, f.getFrameCounter());
        assertEquals(2, f.getFramePort());
        assertEquals(2, f.getStations());
        // Station with the highest SNR
        assertEquals(-100, f.getRssi());
        assertEquals(9.0, f.getSnr());

        CaptureLiveFrameResponseItf e = CaptureDeviceLiveService.toLiveFrame(new Document("_id", id).append("rxTimestampMs", T0));
        assertEquals(-1, e.getPayloadSize());
        assertNull(e.getFrameCounter());
        assertNull(e.getRssi());
        assertEquals(0, e.getStations());
    }

}
