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
package com.disk91.iot.data;

import com.disk91.data.interfaces.DataAggregationClock;
import com.disk91.data.interfaces.DataAggregationPeriod;
import com.disk91.data.interfaces.DataAggregationTargetType;
import com.disk91.data.services.DataAggregationMongoTarget;
import com.disk91.data.interfaces.DataCollection;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

public class DataAggregationClockTests {

    private static final long H = DataAggregationClock.HOUR_MS;
    private static final long D = DataAggregationClock.DAY_MS;
    // 2026-12-13T00:00:00Z
    private static final long DAY0 = Instant.parse("2026-12-13T00:00:00Z").toEpochMilli();

    @Test
    public void testFloorAndDelay() {
        assertEquals(DAY0 + 10 * H, DataAggregationClock.floor(DAY0 + 10 * H + 59 * 60_000L, DataAggregationPeriod.HOUR));
        assertEquals(DAY0, DataAggregationClock.floor(DAY0 + 23 * H, DataAggregationPeriod.DAY));
        assertEquals(DAY0 - D, DataAggregationClock.floor(DAY0 - 1, DataAggregationPeriod.DAY));
        assertEquals(12 * H + 15 * 60_000L, DataAggregationClock.readyDelayMs(12, 15, 0));
        assertEquals(0, DataAggregationClock.readyDelayMs(-1, -5, -1));
        // Minimum age larger than the timezone delay
        assertEquals(24 * H, DataAggregationClock.readyDelayMs(12, 15, 24));
        assertEquals(14 * H, DataAggregationClock.readyDelayMs(14, 0, 2));
    }

    @Test
    public void testHourReadiness() {
        long delay = DataAggregationClock.readyDelayMs(12, 15, 0);
        // Local hour 10:00-11:00 is complete for UTC-12 at 23:00 UTC, + 15 min
        long hour = DAY0 + 10 * H;
        assertFalse(DataAggregationClock.isHourReady(hour, DAY0 + 23 * H + 14 * 60_000L, delay));
        assertTrue(DataAggregationClock.isHourReady(hour, DAY0 + 23 * H + 15 * 60_000L, delay));
        // Expected position at 23:15: the 10:00 hour; at 23:14 the 09:00 hour
        assertEquals(hour, DataAggregationClock.lastReadyHour(DAY0 + 23 * H + 15 * 60_000L, delay));
        assertEquals(hour - H, DataAggregationClock.lastReadyHour(DAY0 + 23 * H + 14 * 60_000L, delay));
        // No timezone behind UTC, no margin: an hour is ready at its end
        assertTrue(DataAggregationClock.isHourReady(hour, hour + H, 0));
        assertEquals(hour, DataAggregationClock.lastReadyHour(hour + H, 0));
    }

    @Test
    public void testDayReadiness() {
        // The day needs its 24 hours aggregated (position on its 23:00 hour)
        assertFalse(DataAggregationClock.isDayReady(DAY0, DAY0 + 22 * H));
        assertTrue(DataAggregationClock.isDayReady(DAY0, DAY0 + 23 * H));
        assertTrue(DataAggregationClock.isDayReady(DAY0, DAY0 + 30 * H));
        assertFalse(DataAggregationClock.isDayReady(DAY0, -1));
        // Expected day: the last day whose hours are all ready
        assertEquals(DAY0, DataAggregationClock.lastReadyDay(DAY0 + 23 * H));
        assertEquals(DAY0 - D, DataAggregationClock.lastReadyDay(DAY0 + 22 * H));
        assertEquals(DAY0, DataAggregationClock.expectedPosition(DataAggregationPeriod.DAY, DAY0 + D + H, 0));
        assertEquals(DAY0 + D - H, DataAggregationClock.expectedPosition(DataAggregationPeriod.HOUR, DAY0 + D, 0));
        assertEquals(0, DataAggregationClock.lagMs(DAY0 + H, DAY0));
        assertEquals(3 * H, DataAggregationClock.lagMs(DAY0, DAY0 + 3 * H));
    }

    @Test
    public void testInitialPositions() {
        long now = DAY0 + 15 * H + 30 * 60_000L;
        // Next hour aggregated = the last one ready (14:00 without delay)
        long hourPos = DataAggregationClock.initialHourPosition(now, 0, 0);
        assertEquals(DAY0 + 13 * H, hourPos);
        assertEquals(DAY0 + 13 * H - 2 * D, DataAggregationClock.initialHourPosition(now, 0, 2));
        // First hour 14:00: the first full day covered is the next day
        assertEquals(DAY0, DataAggregationClock.initialDayPosition(hourPos + H));
        // First hour at midnight: that day is fully covered
        assertEquals(DAY0 - D, DataAggregationClock.initialDayPosition(DAY0));
    }

    @Test
    public void testRawWindowAndNames() {
        assertEquals(DAY0 - 14 * H, DataAggregationClock.rawFromMs(DAY0));
        assertEquals(DAY0 + H + 12 * H, DataAggregationClock.rawToMs(DAY0 + H));
        assertEquals("data_hour_calc", DataAggregationMongoTarget.getCollectionName(DataCollection.CALCULATION, DataAggregationPeriod.HOUR));
        assertEquals("data_day_first_last", DataAggregationMongoTarget.getCollectionName(DataCollection.FIRST_LAST, DataAggregationPeriod.DAY));
        assertEquals(DataAggregationPeriod.DAY, DataAggregationPeriod.fromValue("Day"));
        assertNull(DataAggregationPeriod.fromValue("week"));
        assertEquals(DataAggregationTargetType.MONGO, DataAggregationTargetType.fromValue(" mongo "));
        assertNull(DataAggregationTargetType.fromValue("s3"));
    }

    @Test
    public void testRecalculationHelpers() {
        // Ceil: end of the period containing the instant, the instant itself when aligned
        assertEquals(DAY0 + H, DataAggregationClock.ceil(DAY0 + 1, DataAggregationPeriod.HOUR));
        assertEquals(DAY0 + H, DataAggregationClock.ceil(DAY0 + H, DataAggregationPeriod.HOUR));
        assertEquals(DAY0 + D, DataAggregationClock.ceil(DAY0 + 5 * H, DataAggregationPeriod.DAY));
        // Raw values kept forever without retention
        assertTrue(DataAggregationClock.isRawRetained(0, DAY0, 0));
        // Retention 30 days: the values of a period (from 14h before it, UTC+14) must be newer than now - 30 days
        long now = DAY0 + 12 * H;
        assertTrue(DataAggregationClock.isRawRetained(now - 30 * D + 14 * H, now, 30));
        assertFalse(DataAggregationClock.isRawRetained(now - 30 * D + 13 * H, now, 30));
        assertFalse(DataAggregationClock.isRawRetained(now - 40 * D, now, 30));
    }
}
