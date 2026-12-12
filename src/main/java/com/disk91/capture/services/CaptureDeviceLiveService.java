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

import com.disk91.capture.api.interfaces.CaptureLiveFrameResponseItf;
import com.disk91.capture.config.CaptureConfig;
import com.disk91.capture.services.stats.StatsFrame;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.common.tools.exceptions.ITTooManyException;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.services.DeviceManagementService;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@Service
public class CaptureDeviceLiveService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // Frames read for one device at each poll (protection)
    protected static final int POLL_MAX_FRAMES = 500;
    // Ids of the frames already sent kept per stream, larger than the frames of a storage delay
    protected static final int SENT_IDS_MAX = 2_000;

    @Autowired
    protected CaptureConfig captureConfig;

    @Autowired
    protected MongoTemplate mongoTemplate;

    @Autowired
    protected DeviceManagementService deviceManagementService;

    @Autowired
    protected CaptureDeviceStatsService captureDeviceStatsService;

    /**
     * Output of a stream, the SSE emitter in production
     */
    public interface LiveSink {
        void send(String event, String id, Object data) throws IOException;
        void complete();

        /**
         * Write a comment line ignored by the client: a write is the only way to detect a client gone
         * @throws IOException - when the client is gone
         */
        default void heartbeat() throws IOException {}
    }

    /**
     * One open stream on a device
     */
    public static class LiveSubscriber {
        protected final String login;
        protected final String deviceId;
        protected final LiveSink sink;
        protected final long openedMs;
        protected final long expiresMs;
        protected long cursorMs;
        protected long lastSendMs;
        protected volatile boolean closed = false;
        protected final LinkedHashSet<String> sentIds = new LinkedHashSet<>();

        protected LiveSubscriber(String login, String deviceId, LiveSink sink, long openedMs, long expiresMs) {
            this.login = login;
            this.deviceId = deviceId;
            this.sink = sink;
            this.openedMs = openedMs;
            this.expiresMs = expiresMs;
            this.lastSendMs = openedMs;
        }

        /**
         * Remember a sent frame, false when already sent
         */
        protected boolean markSent(String id) {
            if ( !sentIds.add(id) ) return false;
            if ( sentIds.size() > SENT_IDS_MAX ) {
                Iterator<String> it = sentIds.iterator();
                it.next();
                it.remove();
            }
            return true;
        }
    }

    protected final CopyOnWriteArrayList<LiveSubscriber> subscribers = new CopyOnWriteArrayList<>();
    protected final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    @PreDestroy
    protected void destroy() {
        for ( LiveSubscriber s : subscribers ) close(s);
        workers.shutdownNow();
    }

    // ================================================================================================================
    // API
    // ================================================================================================================

    /**
     * Open a real time stream (Server Sent Events) on the frames of a device. The stream sends an "open" event,
     * the last frames already stored, then each new stored frame ("frame" events) and a "ping" event to keep the
     * connection alive. The stream is closed by the server after the maximum duration, the client reconnects.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param req - request for IP tracing
     * @return the SSE emitter
     * @throws ITParseException - when the id is invalid
     * @throws ITRightException - when the requester has no read access to the device
     * @throws ITNotFoundException - when the device does not exist
     * @throws ITTooManyException - when the requester or the instance has too many open streams
     */
    public SseEmitter openDeviceLive(
            String requester,
            boolean isGodAdmin,
            String id,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException, ITTooManyException {
        Device d = deviceManagementService.getReadableDevice(requester, isGodAdmin, id);
        long durationMs = Math.max(60, captureConfig.getCaptureLiveMaxDurationS()) * 1000L;
        SseEmitter emitter = new SseEmitter(durationMs + 10_000);
        LiveSink sink = new LiveSink() {
            @Override
            public void send(String event, String eid, Object data) throws IOException {
                SseEmitter.SseEventBuilder b = SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON);
                if ( eid != null ) b.id(eid);
                emitter.send(b);
            }
            @Override
            public void complete() {
                emitter.complete();
            }
            @Override
            public void heartbeat() throws IOException {
                emitter.send(SseEmitter.event().comment(""));
            }
        };
        LiveSubscriber s = subscribe(requester, d.getId(), sink, Now.NowUtcMs(), durationMs);
        // The client closed the connection or the stream timed out
        emitter.onCompletion(() -> unsubscribe(s));
        emitter.onTimeout(() -> close(s));
        emitter.onError((x) -> unsubscribe(s));
        return emitter;
    }

    /**
     * Register a stream and send the first events: "open" with the stream parameters, then the last stored frames.
     * Rights must be verified by the caller (used directly by the functional tests).
     * @param login - requester
     * @param deviceId - device id, rights already verified
     * @param sink - stream output
     * @param nowMs - current time
     * @param durationMs - maximum duration of the stream
     * @return the subscriber
     * @throws ITTooManyException - when the requester or the instance has too many open streams
     */
    public LiveSubscriber subscribe(String login, String deviceId, LiveSink sink, long nowMs, long durationMs)
            throws ITTooManyException {
        LiveSubscriber s = new LiveSubscriber(login, deviceId, sink, nowMs, nowMs + durationMs);
        synchronized (subscribers) {
            if ( subscribers.size() >= captureConfig.getCaptureLiveMaxTotal() ) {
                log.warn("[capture] Real time stream refused for {}, instance limit reached", login);
                throw new ITTooManyException("capture-live-too-many");
            }
            long mine = subscribers.stream().filter(x -> x.login.equals(login)).count();
            if ( mine >= captureConfig.getCaptureLiveMaxPerUser() ) {
                log.warn("[capture] Real time stream refused for {}, user limit reached", login);
                throw new ITTooManyException("capture-live-too-many");
            }
            subscribers.add(s);
        }
        log.debug("[capture] Real time stream opened by {} on device {}", login, deviceId);

        // The frames stored late (asynchronous storage) are read again at each poll, the ids avoid duplicates
        long lag = captureDeviceStatsService.getStoreLagMs();
        s.cursorMs = nowMs - lag;
        synchronized (s) {
            try {
                HashMap<String, Object> open = new HashMap<>();
                open.put("deviceId", deviceId);
                open.put("pollMs", captureConfig.getCaptureLivePollMs());
                open.put("expiresMs", s.expiresMs);
                s.sink.send("open", null, open);
                List<Document> last = readLastFrames(deviceId, captureConfig.getCaptureLiveInitialFrames());
                for ( Document doc : last ) sendFrame(s, doc);
            } catch (Exception x) {
                log.debug("[capture] Real time stream closed during the opening for device {}", deviceId);
                close(s);
            }
        }
        return s;
    }

    /**
     * Remove a stream from the list
     * @param s - subscriber
     */
    protected void unsubscribe(LiveSubscriber s) {
        s.closed = true;
        if ( subscribers.remove(s) ) log.debug("[capture] Real time stream closed on device {}", s.deviceId);
    }

    /**
     * Close a stream and remove it
     * @param s - subscriber
     */
    protected void close(LiveSubscriber s) {
        unsubscribe(s);
        try {
            s.sink.complete();
        } catch (Exception ignored) {}
    }

    /**
     * Number of open streams, for the tests and the monitoring
     * @return the number of streams
     */
    public int getStreamCount() {
        return subscribers.size();
    }

    // ================================================================================================================
    // Polling
    // ================================================================================================================

    /**
     * Read the new frames of the watched devices and send them to the streams. One query per device whatever the
     * number of streams on it, devices processed in parallel. Close the expired streams, send the keep alive, or a
     * heartbeat comment to detect the streams closed by the client.
     */
    @Scheduled(fixedDelayString = "${capture.live.poll.ms:5000}", initialDelay = 10_000)
    protected void pollLive() {
        if ( subscribers.isEmpty() ) return;
        pollLive(Now.NowUtcMs());
    }

    /**
     * Polling, with the current time given for the functional tests
     * @param nowMs - current time
     */
    public void pollLive(long nowMs) {
        // Expired streams, the client reconnects
        for ( LiveSubscriber s : subscribers ) {
            if ( nowMs >= s.expiresMs ) {
                log.debug("[capture] Real time stream on device {} expired", s.deviceId);
                close(s);
            }
        }

        // Group the streams by device
        HashMap<String, List<LiveSubscriber>> byDevice = new HashMap<>();
        for ( LiveSubscriber s : subscribers ) {
            if ( !s.closed ) byDevice.computeIfAbsent(s.deviceId, k -> new ArrayList<>()).add(s);
        }
        long lag = captureDeviceStatsService.getStoreLagMs();
        long pingMs = Math.max(5, captureConfig.getCaptureLivePingS()) * 1000L;

        ArrayList<Future<?>> tasks = new ArrayList<>();
        for ( Map.Entry<String, List<LiveSubscriber>> e : byDevice.entrySet() ) {
            tasks.add(workers.submit(() -> pollDevice(e.getKey(), e.getValue(), nowMs, lag, pingMs)));
        }
        // Wait for this poll before the next one
        for ( Future<?> f : tasks ) {
            try {
                f.get(30, TimeUnit.SECONDS);
            } catch (Exception x) {
                log.warn("[capture] Real time poll task failed or too long");
            }
        }
    }

    /**
     * Read the new frames of one device and send them to its streams
     * @param deviceId - device id
     * @param subs - streams of the device
     * @param nowMs - current time
     * @param lag - storage delay
     * @param pingMs - keep alive period
     */
    protected void pollDevice(String deviceId, List<LiveSubscriber> subs, long nowMs, long lag, long pingMs) {
        long from = Long.MAX_VALUE;
        for ( LiveSubscriber s : subs ) from = Math.min(from, s.cursorMs);
        List<Document> frames;
        try {
            Query q = new Query(Criteria.where("metadata.deviceId").is(deviceId).and("rxTimestampMs").gte(from));
            liveFields(q);
            q.with(Sort.by(Sort.Direction.ASC, "rxTimestampMs"));
            q.limit(POLL_MAX_FRAMES);
            frames = mongoTemplate.find(q, Document.class, CaptureDeviceStatsService.PIVOT_COLLECTION);
        } catch (Exception x) {
            log.error("[capture] Real time read failed for device {}: {}", deviceId, x.getClass().getSimpleName());
            return;
        }
        for ( LiveSubscriber s : subs ) {
            synchronized (s) {
                if ( s.closed ) continue;
                try {
                    for ( Document doc : frames ) {
                        if ( StatsFrame.asLong(doc.get("rxTimestampMs")) >= s.cursorMs ) sendFrame(s, doc);
                    }
                    if ( nowMs - s.lastSendMs >= pingMs ) {
                        s.sink.send("ping", null, Collections.singletonMap("timeMs", nowMs));
                        s.lastSendMs = nowMs;
                    } else {
                        // A closed connection is only detected on a write: without it, a stream closed by the client
                        // (reload, navigation) stays counted in the limits until the next ping
                        s.sink.heartbeat();
                    }
                    s.cursorMs = Math.max(s.cursorMs, nowMs - lag);
                } catch (Exception x) {
                    // Client gone
                    close(s);
                }
            }
        }
    }

    // ================================================================================================================
    // Frames
    // ================================================================================================================

    /**
     * Fields of the stored pivot used by the real time frames
     * @param q - query to complete
     */
    protected static void liveFields(Query q) {
        q.fields().include("_id").include("rxTimestampMs").include("payloadSize").include("nwkStatus").include("status")
                .include("metadata.nwkTimestamp").include("metadata.frameCounterUp").include("metadata.framePort")
                .include("nwkStations.rssi").include("nwkStations.snr");
    }

    /**
     * Read the last stored frames of a device
     * @param deviceId - device id
     * @param count - number of frames
     * @return the frames, oldest first
     */
    protected List<Document> readLastFrames(String deviceId, int count) {
        if ( count <= 0 ) return new ArrayList<>();
        Query q = new Query(Criteria.where("metadata.deviceId").is(deviceId));
        liveFields(q);
        q.with(Sort.by(Sort.Direction.DESC, "rxTimestampMs"));
        q.limit(count);
        List<Document> r = new ArrayList<>(mongoTemplate.find(q, Document.class, CaptureDeviceStatsService.PIVOT_COLLECTION));
        Collections.reverse(r);
        return r;
    }

    /**
     * Send a frame when not already sent on this stream, the caller holds the subscriber lock
     * @param s - subscriber
     * @param doc - stored pivot (projection of liveFields)
     * @throws IOException - when the client is gone
     */
    protected void sendFrame(LiveSubscriber s, Document doc) throws IOException {
        CaptureLiveFrameResponseItf f = toLiveFrame(doc);
        if ( f.getId() == null || !s.markSent(f.getId()) ) return;
        s.sink.send("frame", f.getId(), f);
        s.lastSendMs = Now.NowUtcMs();
    }

    /**
     * Convert a stored pivot into a real time frame, the radio values are the ones of the station with the highest SNR
     * @param doc - stored pivot (projection of liveFields)
     * @return the frame
     */
    public static CaptureLiveFrameResponseItf toLiveFrame(Document doc) {
        CaptureLiveFrameResponseItf f = new CaptureLiveFrameResponseItf();
        Object oid = doc.get("_id");
        f.setId( oid instanceof ObjectId o ? o.toHexString() : ( oid != null ? oid.toString() : null ) );
        f.setRxTimestampMs(StatsFrame.asLong(doc.get("rxTimestampMs")));
        f.setPayloadSize( doc.get("payloadSize") instanceof Number n ? n.intValue() : -1 );
        f.setNwkStatus( doc.get("nwkStatus") != null ? doc.get("nwkStatus").toString() : null );
        f.setStatus( doc.get("status") != null ? doc.get("status").toString() : null );
        if ( doc.get("metadata") instanceof Document m ) {
            f.setNwkTimestamp(StatsFrame.asLong(m.get("nwkTimestamp")));
            if ( m.get("frameCounterUp") instanceof Number n ) f.setFrameCounter(n.intValue());
            if ( m.get("framePort") instanceof Number n ) f.setFramePort(n.intValue());
        }
        int count = 0;
        if ( doc.get("nwkStations") instanceof List<?> stations ) {
            for ( Object o : stations ) {
                if ( !(o instanceof Document st) ) continue;
                count++;
                double snr = StatsFrame.asDouble(st.get("snr"));
                if ( f.getSnr() == null || snr > f.getSnr() ) {
                    f.setSnr(snr);
                    f.setRssi((int) StatsFrame.asLong(st.get("rssi")));
                }
            }
        }
        f.setStations(count);
        return f;
    }

}
