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

import org.bson.Document;

import java.util.List;

/**
 * Metrics of one received frame used by the device statistics, extracted from a stored pivot
 * @param rxTimestampMs - platform reception time in ms
 * @param frameCounter - uplink frame counter
 * @param stations - number of network stations that received the frame
 * @param bestRssi - RSSI of the station with the best RSSI, null without station
 * @param bestSnr - best SNR of all the stations, null without station
 * @param noiseFloor - RSSI - SNR of the station with the best RSSI, null without station
 */
public record StatsFrame(
        long rxTimestampMs,
        long frameCounter,
        int stations,
        Integer bestRssi,
        Double bestSnr,
        Double noiseFloor
) {

    /**
     * Build the frame metrics from the stored pivot (projection: rxTimestampMs, metadata.frameCounterUp,
     * nwkStations.rssi, nwkStations.snr)
     * @param d - pivot document
     * @return the frame metrics
     */
    public static StatsFrame fromDocument(Document d) {
        long rx = asLong(d.get("rxTimestampMs"));
        // Unknown counter: -1, never 0 which is a valid counter value
        long counter = -1;
        Object meta = d.get("metadata");
        if ( meta instanceof Document m && m.get("frameCounterUp") instanceof Number n ) counter = n.longValue();

        int count = 0;
        Integer bestRssi = null;
        Double bestSnr = null;
        Double noise = null;
        Object st = d.get("nwkStations");
        if ( st instanceof List<?> stations ) {
            for ( Object o : stations ) {
                if ( !(o instanceof Document s) ) continue;
                count++;
                int rssi = (int) asLong(s.get("rssi"));
                double snr = asDouble(s.get("snr"));
                // The noise floor is computed on the station with the best RSSI
                if ( bestRssi == null || rssi > bestRssi ) {
                    bestRssi = rssi;
                    noise = rssi - snr;
                }
                if ( bestSnr == null || snr > bestSnr ) bestSnr = snr;
            }
        }
        return new StatsFrame(rx, counter, count, bestRssi, bestSnr, noise);
    }

    public static long asLong(Object o) {
        return ( o instanceof Number n ) ? n.longValue() : 0;
    }

    public static double asDouble(Object o) {
        return ( o instanceof Number n ) ? n.doubleValue() : 0.0;
    }

}
