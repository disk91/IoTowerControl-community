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

import com.disk91.data.aggregators.DataCounterAccumulator;
import com.disk91.data.interfaces.DataAggregationClock;
import com.disk91.devices.mdb.entities.Device;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

public class DataCounterAccumulatorTests {

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static DataCounterAccumulator run(BigDecimal baseline, String... values) {
        DataCounterAccumulator a = new DataCounterAccumulator(baseline);
        long t = 1000;
        for ( String v : values ) a.add(t++, ( v == null ) ? null : d(v));
        return a;
    }

    @Test
    public void testIncreaseFromPreviousHour() {
        // Monotonic counter: increase from the last value of the previous hour
        DataCounterAccumulator a = run(d("100"), "105", "110", "120");
        assertEquals(0, d("20").compareTo(a.getIncrease()));
        assertEquals(0, a.getResets());
        assertEquals(3, a.getCount());
        assertEquals(0, d("120").compareTo(a.getLast()));
        assertEquals(1002, a.getLastTimeMs());
    }

    @Test
    public void testResets() {
        // 105 -> 120 (+15), reset to 3 (+3), 10 (+7), reset to 0 (+0), 4 (+4) = 29, sum of the segment maxima above their start
        DataCounterAccumulator a = run(d("105"), "110", "120", "3", "10", "0", "4");
        assertEquals(0, d("29").compareTo(a.getIncrease()));
        assertEquals(2, a.getResets());
        assertEquals(0, d("4").compareTo(a.getLast()));
        // Reset at the hour boundary: the previous hour ended at 50, the counter restarted
        a = run(d("50"), "5", "8");
        assertEquals(0, d("8").compareTo(a.getIncrease()));
        assertEquals(1, a.getResets());
        // Baseline 0 (counter restarted each period): sum of the maxima of the segments
        a = run(BigDecimal.ZERO, "10", "20", "5", "8");
        assertEquals(0, d("28").compareTo(a.getIncrease()));
    }

    @Test
    public void testNoBaseline() {
        // First data of the counter: the first value is the start, nothing counted before it
        DataCounterAccumulator a = run(null, "1000", "1004", "2", "3");
        assertEquals(0, d("7").compareTo(a.getIncrease()));
        assertEquals(1, a.getResets());
        // Single value, no baseline: no increase but the last value is known for the next hour
        a = run(null, "1000");
        assertEquals(0, BigDecimal.ZERO.compareTo(a.getIncrease()));
        assertEquals(1, a.getCount());
        assertEquals(0, d("1000").compareTo(a.getLast()));
    }

    @Test
    public void testIgnoredAndTypes() {
        // Invalid values are ignored, the counter keeps its state
        DataCounterAccumulator a = run(d("1"), "2", null, "4");
        assertEquals(0, d("3").compareTo(a.getIncrease()));
        assertEquals(2, a.getCount());
        assertTrue(a.isIntegral());
        assertEquals(3L, DataCounterAccumulator.toStored(a.getIncrease(), a.isIntegral()));
        // Decimal values give a double result
        a = run(d("1.5"), "2.25", "3");
        assertFalse(a.isIntegral());
        assertEquals(1.5, DataCounterAccumulator.toStored(a.getIncrease(), a.isIntegral()));
        // A decimal value stays decimal, even without decimal part
        assertFalse(DataCounterAccumulator.isIntegral(d("3.000")));
        assertFalse(DataCounterAccumulator.isIntegral(DataCounterAccumulator.toDecimal(30.0)));
        assertTrue(DataCounterAccumulator.isIntegral(DataCounterAccumulator.toDecimal(30L)));
        assertTrue(DataCounterAccumulator.isIntegral(d("3")));
        // Conversion of the stored values
        assertEquals(0, d("12").compareTo(DataCounterAccumulator.toDecimal(12)));
        assertEquals(0, d("12").compareTo(DataCounterAccumulator.toDecimal(12L)));
        assertEquals(0, d("1.5").compareTo(DataCounterAccumulator.toDecimal(1.5)));
        assertEquals(0, d("7").compareTo(DataCounterAccumulator.toDecimal(new Decimal128(7))));
        assertEquals(0, d("42").compareTo(DataCounterAccumulator.toDecimal(" 42 ")));
        assertNull(DataCounterAccumulator.toDecimal("abc"));
        assertNull(DataCounterAccumulator.toDecimal(Double.NaN));
        assertNull(DataCounterAccumulator.toDecimal(true));
        assertNull(DataCounterAccumulator.toDecimal(null));
    }

    @Test
    public void testAggregationHourOfShiftedTimezones() {
        // Timezones with half hour offsets: the local hour 10:00-11:00 is not aligned on the UTC hours, the aggregation
        // time is aligned. Kolkata (UTC+5:30): local 10:00 = 04:30Z; St John's (UTC-3:30, winter): local 10:00 = 13:30Z
        long localTen = Instant.parse("2001-03-10T10:00:00Z").toEpochMilli();
        long kolkata = Instant.parse("2001-03-10T04:30:00Z").toEpochMilli();
        long stJohns = Instant.parse("2001-03-10T13:30:00Z").toEpochMilli();
        assertEquals(localTen, Device.toAggregationTimeMs(kolkata, "Asia/Kolkata"));
        assertEquals(localTen, Device.toAggregationTimeMs(stJohns, "America/St_Johns"));
        // Both are in the window of real times read for the local hour
        assertTrue(kolkata >= DataAggregationClock.rawFromMs(localTen));
        assertTrue(stJohns + 3_599_000 < DataAggregationClock.rawToMs(localTen + DataAggregationClock.HOUR_MS));
    }
}
