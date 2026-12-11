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
package com.disk91.capture.tests;

import com.disk91.capture.api.interfaces.CaptureDeviceStatsResponseItf;
import com.disk91.capture.api.interfaces.CaptureLiveFrameResponseItf;
import com.disk91.capture.api.interfaces.CaptureStatsHourResponseItf;
import com.disk91.capture.api.interfaces.CaptureStatsRadioResponseItf;
import com.disk91.capture.config.CaptureConfig;
import com.disk91.capture.interfaces.CaptureDataPivot;
import com.disk91.capture.interfaces.sub.CaptureNwkStation;
import com.disk91.capture.mdb.entities.CapturePivotRaw;
import com.disk91.capture.services.CaptureDeviceLiveService;
import com.disk91.capture.services.CaptureDeviceStatsService;
import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.common.tools.exceptions.ITTooManyException;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.devices.services.DeviceCache;
import com.disk91.users.tests.UsersTestsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Functional tests of the device statistics and of the real time frames
 */
@Service
public class CaptureStatsTestsService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    protected static final String TEST_DEVICE_NAME = "Test Device for Capture Statistics";
    protected static final long MIN = 60_000L;

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected CaptureConfig captureConfig;

    @Autowired
    protected CaptureDeviceStatsService captureDeviceStatsService;

    @Autowired
    protected CaptureDeviceLiveService captureDeviceLiveService;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DevicesRepository devicesRepository;

    protected void check(boolean ok, String what) throws ITParseException {
        if ( ok ) {
            commonTestsService.success("[capture] {} verified", what);
        } else {
            commonTestsService.error("[capture] {} check failed", what);
            throw new ITParseException("[capture] " + what + " check failed");
        }
    }

    protected interface Action {
        void run() throws Exception;
    }

    protected void expectFailure(String what, Class<? extends Exception> type, String slug, Action a) throws ITParseException {
        try {
            a.run();
        } catch (Exception x) {
            if ( type.isInstance(x) && slug.equals(x.getMessage()) ) {
                commonTestsService.success("[capture] {} rejected as expected ({})", what, slug);
                return;
            }
            commonTestsService.error("[capture] {} failed with {} {}", what, x.getClass().getSimpleName(), x.getMessage());
            throw new ITParseException("[capture] " + what + " unexpected failure");
        }
        commonTestsService.error("[capture] {} has not been rejected", what);
        throw new ITParseException("[capture] " + what + " not rejected");
    }

    /**
     * Store a pivot for the test device
     * @param deviceId - device id
     * @param rxMs - reception time
     * @param counter - frame counter
     * @param stations - rssi / snr pairs of the stations
     */
    protected void storeFrame(String deviceId, long rxMs, int counter, double[][] stations) {
        CaptureDataPivot p = CaptureDataPivot.initPivot();
        p.setRxUuid(UUID.randomUUID());
        p.setRxTimestampMs(rxMs);
        p.setPayloadSize(10 + counter % 5);
        p.getMetadata().setDeviceId(deviceId);
        p.getMetadata().setNwkTimestamp(rxMs - 200);
        p.getMetadata().setFrameCounterUp(counter);
        p.getMetadata().setFramePort(2);
        for ( double[] s : stations ) {
            CaptureNwkStation ns = new CaptureNwkStation();
            ns.setStationId("test-station");
            ns.setRssi((int) s[0]);
            ns.setSnr(s[1]);
            p.getNwkStations().add(ns);
        }
        CapturePivotRaw r = new CapturePivotRaw();
        org.springframework.beans.BeanUtils.copyProperties(p, r);
        mongoTemplate.insert(r);
    }

    /**
     * Remove the test device and its frames
     */
    public void cleanTests() {
        for ( Device d : devicesRepository.findAll() ) {
            if ( !TEST_DEVICE_NAME.equals(d.getName()) ) continue;
            mongoTemplate.remove(new Query(Criteria.where("metadata.deviceId").is(d.getId())), CaptureDeviceStatsService.PIVOT_COLLECTION);
            deviceCache.deleteDevice(d, DeviceHistoryReason.NO_REASON);
        }
    }

    /**
     * Run the statistics and real time tests
     * @throws ITParseException - on the first failure
     */
    public void runTests() throws ITParseException {
        commonTestsService.info("[capture] Device statistics and real time frames");
        cleanTests();
        String login = UsersTestsService.testNormalUserLogin;

        // Device without group: only a god admin can read it
        Device dev = Device.newDevice("test-capture-module");
        dev.setName(TEST_DEVICE_NAME);
        dev.setDevState(DeviceState.OPEN);
        dev.addOneCommunicationId("LoRa", "deveui", "70b3d5ffff000001");
        dev = devicesRepository.save(dev);
        final String devId = dev.getId();
        final Device device = dev;

        try {
            // ---- Rights and parameters
            expectFailure("Statistics without access to the device", ITRightException.class, "dev-device-forbidden", () ->
                    captureDeviceStatsService.getDeviceStats(login, false, devId, null));
            expectFailure("Statistics of an unknown device", ITNotFoundException.class, "dev-device-not-found", () ->
                    captureDeviceStatsService.getDeviceStats(login, true, "000000000000000000000000", null));
            expectFailure("Statistics with an invalid id", ITParseException.class, "dev-device-invalid-id", () ->
                    captureDeviceStatsService.getDeviceStats(login, true, "{\"$ne\":1}", null));
            expectFailure("Real time without access to the device", ITRightException.class, "dev-device-forbidden", () ->
                    captureDeviceLiveService.openDeviceLive(login, false, devId, null));

            // ---- Statistics: 6 frames, 6 lost
            long now = Now.NowUtcMs();
            storeFrame(devId, now - 180 * MIN, 10, new double[][]{{-110, 2.0}, {-95, 6.0}});
            storeFrame(devId, now - 175 * MIN, 11, new double[][]{{-100, 9.5}});
            storeFrame(devId, now - 170 * MIN, 13, new double[][]{{-105, 4.0}, {-108, 1.0}, {-112, -3.0}});   // 12 lost
            storeFrame(devId, now - 30 * MIN, 14, new double[][]{{-90, 7.0}});
            storeFrame(devId, now - 25 * MIN, 20, new double[][]{{-99, 3.0}});                               // 15..19 lost
            storeFrame(devId, now - 2 * MIN, 21, new double[][]{});                                         // no station
            storeFrame(devId, now - 26 * 60 * MIN, 1, new double[][]{{-80, 10.0}});                         // out of window

            CaptureDeviceStatsResponseItf s = captureDeviceStatsService.getDeviceStats(login, true, devId, null);
            check(s.getFramesReceived() == 6 && s.getFramesLost() == 6 && s.getFramesTheoretical() == 12, "Frames received / lost / theoretical");
            check(s.getRadio().size() == captureConfig.getCaptureStatsWindowHours() * 60 / captureConfig.getCaptureStatsBucketMinutes()
                    && s.getBucketMinutes() == captureConfig.getCaptureStatsBucketMinutes(), "Radio periods over the window");
            long hourSum = 0, hourLost = 0;
            for ( CaptureStatsHourResponseItf h : s.getHours() ) { hourSum += h.getReceived(); hourLost += h.getLost(); }
            check(hourSum == 6 && hourLost == 6 && s.getHours().size() >= captureConfig.getCaptureStatsWindowHours()
                    && s.getHours().size() <= captureConfig.getCaptureStatsWindowHours() + 1
                    && s.getHours().getFirst().getStartMs() % 3_600_000L == 0, "Hourly counters");
            check(s.getBestRssi() == -90 && s.getBestSnr() == 9.5 && s.getStationsMin() == 1 && s.getStationsMax() == 3,
                    "Best RSSI, best SNR and stations");
            // Noise floor: station with the best RSSI of each frame: -95-6, -100-9.5, -105-4, -90-7, -99-3
            check(Math.abs(s.getNoiseFloor() - (-103.7)) < 0.01 && Math.abs(s.getStationsAvg() - 1.6) < 0.01, "Noise floor and average stations");
            CaptureStatsRadioResponseItf last = s.getRadio().getLast();
            check(last.getFrames() + s.getRadio().get(s.getRadio().size() - 2).getFrames() >= 1, "Recent frame in the last periods");
            check(s.getRadio().stream().filter(p -> p.getFrames() == 0).allMatch(p -> p.getBestRssi() == null && p.getStationsAvg() == null),
                    "Empty periods without radio values");
            check(s.getNextRefreshMs() == s.getComputedAtMs() + captureConfig.getCaptureStatsRefreshMinutes() * MIN && !s.isTruncated(),
                    "Next refresh time");

            // ---- Cache: a new frame is not seen before the refresh period
            storeFrame(devId, Now.NowUtcMs() - MIN, 22, new double[][]{{-97, 5.0}});
            CaptureDeviceStatsResponseItf c = captureDeviceStatsService.getDeviceStats(login, true, devId, null);
            check(c.getComputedAtMs() == s.getComputedAtMs() && c.getFramesReceived() == 6, "Statistics served from the cache");
            CaptureDeviceStatsResponseItf r = captureDeviceStatsService.computeStats(device, s.getComputedAtMs() + captureConfig.getCaptureStatsRefreshMinutes() * MIN);
            check(r.getComputedAtMs() > s.getComputedAtMs() && r.getFramesReceived() == 7 && r.getFramesLost() == 6, "Incremental refresh after the period");

            // ---- Real time stream
            final ArrayList<String[]> events = new ArrayList<>();
            final ArrayList<Object> data = new ArrayList<>();
            final boolean[] completed = {false};
            CaptureDeviceLiveService.LiveSink sink = new CaptureDeviceLiveService.LiveSink() {
                @Override
                public synchronized void send(String event, String id, Object d) {
                    events.add(new String[]{event, id});
                    data.add(d);
                }
                @Override
                public void complete() {
                    completed[0] = true;
                }
            };
            long t = Now.NowUtcMs();
            int before = captureDeviceLiveService.getStreamCount();
            captureDeviceLiveService.subscribe(login, devId, sink, t, 60 * MIN);
            long frames = events.stream().filter(e -> e[0].equals("frame")).count();
            check(events.getFirst()[0].equals("open") && frames == Math.min(8, captureConfig.getCaptureLiveInitialFrames()), "Stream opening with the last frames");
            CaptureLiveFrameResponseItf lf = (CaptureLiveFrameResponseItf) data.getLast();
            check(lf.getFrameCounter() == 22 && lf.getFramePort() == 2 && lf.getStations() == 1 && lf.getRssi() == -97
                    && lf.getSnr() == 5.0 && lf.getNwkTimestamp() == lf.getRxTimestampMs() - 200 && lf.getPayloadSize() == 12
                    && "CAP_STATUS_SUCCESS".equals(lf.getStatus()) && lf.getId() != null, "Real time frame content");

            // A new frame is sent once, the frames already sent are not repeated
            storeFrame(devId, Now.NowUtcMs(), 23, new double[][]{{-101, 2.5}, {-96, 0.5}});
            int n = events.size();
            captureDeviceLiveService.pollLive(t + 5_000);
            captureDeviceLiveService.pollLive(t + 10_000);
            List<String[]> added = events.subList(n, events.size());
            check(added.size() == 1 && added.getFirst()[0].equals("frame") && ((CaptureLiveFrameResponseItf) data.getLast()).getFrameCounter() == 23
                    && ((CaptureLiveFrameResponseItf) data.getLast()).getRssi() == -101, "New frame sent once");
            captureDeviceLiveService.pollLive(t + 10_000 + captureConfig.getCaptureLivePingS() * 1000L);
            check(events.getLast()[0].equals("ping"), "Keep alive");

            // Limit of streams per user
            for ( int i = 1 ; i < captureConfig.getCaptureLiveMaxPerUser() ; i++ ) {
                captureDeviceLiveService.subscribe(login, devId, sink, t, 60 * MIN);
            }
            expectFailure("Stream over the user limit", ITTooManyException.class, "capture-live-too-many", () ->
                    captureDeviceLiveService.subscribe(login, devId, sink, t, 60 * MIN));

            // Expiration closes the streams
            captureDeviceLiveService.pollLive(t + 61 * MIN);
            check(completed[0] && captureDeviceLiveService.getStreamCount() == before, "Streams closed at expiration");

        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            log.error("[capture] Statistics tests failed", x);
            throw new ITParseException("[capture] Statistics tests failed " + x.getMessage());
        } finally {
            cleanTests();
        }
    }

}
