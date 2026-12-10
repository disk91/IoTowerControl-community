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
package com.disk91.iot.devices;

import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceHistory;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Aggregation time: local time of the device written as a UTC time, so a UTC day search returns the local day
 */
public class DeviceAggregationTimeTests {

    private static long ms(String isoUtc) {
        return Instant.parse(isoUtc).toEpochMilli();
    }

    private static long agg(String isoUtc, String tz) {
        return Device.toAggregationTimeMs(ms(isoUtc), tz);
    }

    @Test
    public void testUtcAndDefaults() {
        assertEquals(ms("2026-07-01T10:15:00Z"), agg("2026-07-01T10:15:00Z", "UTC"));
        assertEquals(ms("2026-07-01T10:15:00Z"), agg("2026-07-01T10:15:00Z", null), "null timezone is UTC");
        assertEquals(ms("2026-07-01T10:15:00Z"), agg("2026-07-01T10:15:00Z", ""), "empty timezone is UTC");
        assertEquals(ms("2026-07-01T10:15:00Z"), agg("2026-07-01T10:15:00Z", "Mars/Olympus"), "unknown timezone is UTC");
    }

    @Test
    public void testSummerAndWinter() {
        // Europe/Paris summer (UTC+2): local midnight is 22:00 UTC the day before
        assertEquals(ms("2026-07-01T00:00:00Z"), agg("2026-06-30T22:00:00Z", "Europe/Paris"));
        assertEquals(ms("2026-07-01T02:00:00Z"), agg("2026-07-01T00:00:00Z", "Europe/Paris"));
        // Europe/Paris winter (UTC+1)
        assertEquals(ms("2026-12-10T00:00:00Z"), agg("2026-12-09T23:00:00Z", "Europe/Paris"));
        // Negative offset: America/New_York winter (UTC-5)
        assertEquals(ms("2026-12-10T00:00:00Z"), agg("2026-12-10T05:00:00Z", "America/New_York"));
        // Half hour offset: Asia/Kolkata (UTC+5:30)
        assertEquals(ms("2026-12-10T00:00:00Z"), agg("2026-12-09T18:30:00Z", "Asia/Kolkata"));
    }

    @Test
    public void testLocalDaySearch() {
        // A UTC day search [00:00, 24:00[ on the aggregation time returns exactly the local day of the device
        long dayStart = ms("2026-07-01T00:00:00Z");
        long dayEnd = ms("2026-07-02T00:00:00Z");
        String tz = "Europe/Paris";
        assertTrue(agg("2026-06-30T21:59:59Z", tz) < dayStart, "23:59:59 local the day before");
        long first = agg("2026-06-30T22:00:00Z", tz);
        assertTrue(first >= dayStart && first < dayEnd, "00:00 local");
        long last = agg("2026-07-01T21:59:59Z", tz);
        assertTrue(last >= dayStart && last < dayEnd, "23:59:59 local");
        assertTrue(agg("2026-07-01T22:00:00Z", tz) >= dayEnd, "00:00 local the day after");
    }

    @Test
    public void testDaylightSavingChanges() {
        String tz = "Europe/Paris";
        // Spring 2026-03-29: 02:00 local jumps to 03:00, the 02:xx local hour is empty
        assertEquals(ms("2026-03-29T01:59:00Z"), agg("2026-03-29T00:59:00Z", tz));
        assertEquals(ms("2026-03-29T03:00:00Z"), agg("2026-03-29T01:00:00Z", tz));
        // Autumn 2026-10-25: 03:00 local goes back to 02:00, the 02:xx local hour gets 2 real hours
        assertEquals(ms("2026-10-25T02:30:00Z"), agg("2026-10-25T00:30:00Z", tz));
        assertEquals(ms("2026-10-25T02:30:00Z"), agg("2026-10-25T01:30:00Z", tz));
    }

    @Test
    public void testDeviceTimezone() {
        Device d = Device.newDevice("test");
        assertEquals("UTC", d.getTimezone());
        assertEquals(ms("2026-07-01T00:00:00Z"), d.getAggregationTimeMs(ms("2026-07-01T00:00:00Z")));
        d.setTimezone("Europe/Paris");
        assertEquals(ms("2026-07-01T00:00:00Z"), d.getAggregationTimeMs(ms("2026-06-30T22:00:00Z")));

        // Copies and old documents
        assertEquals("Europe/Paris", d.clone().getTimezone());
        assertEquals("Europe/Paris", DeviceHistory.getDeviceHistory(d, DeviceHistoryReason.values()[0]).getTimezone());
        d.setTimezone(null);
        assertEquals("UTC", d.getTimezone(), "device created before the timezone support");
    }
}
