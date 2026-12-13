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

import com.disk91.data.aggregators.DataCalcAccumulator;
import com.disk91.data.aggregators.DataCounterAccumulator;
import com.disk91.data.aggregators.DataDistinctAccumulator;
import com.disk91.data.aggregators.DataFirstLastAccumulator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DataValueAccumulatorTests {

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test
    public void testCalcIntegers() {
        DataCalcAccumulator a = new DataCalcAccumulator();
        for ( String v : new String[]{ "4", "10", "-2", "8" } ) a.add(d(v));
        a.add(null);
        assertEquals(4, a.getCount());
        assertEquals(0, d("20").compareTo(a.getSum()));
        assertEquals(0, d("-2").compareTo(a.getMin()));
        assertEquals(0, d("10").compareTo(a.getMax()));
        assertEquals(5.0, a.getAvg().doubleValue());
        assertTrue(a.isIntegral());
        assertEquals(20L, DataCounterAccumulator.toStored(a.getSum(), a.isIntegral()));
    }

    @Test
    public void testCalcDecimalsAndAverage() {
        DataCalcAccumulator a = new DataCalcAccumulator();
        for ( String v : new String[]{ "21.5", "22", "23" } ) a.add(d(v));
        assertFalse(a.isIntegral());
        assertEquals(66.5, DataCounterAccumulator.toStored(a.getSum(), a.isIntegral()));
        assertEquals(23.0, DataCounterAccumulator.toStored(a.getMax(), a.isIntegral()));
        assertEquals(21.5, DataCounterAccumulator.toStored(a.getMin(), a.isIntegral()));
        // 66.5 / 3, 16 significant digits
        assertEquals(22.16666666666667, a.getAvg().doubleValue(), 1e-12);
        assertNull(new DataCalcAccumulator().getAvg());
    }

    @Test
    public void testCalcMergeEqualsRaw() {
        // The day built from its hours is identical to the day built from all the values
        String[][] hours = { { "3", "7" }, { "1.5" }, { "12", "4", "6" } };
        DataCalcAccumulator all = new DataCalcAccumulator();
        DataCalcAccumulator day = new DataCalcAccumulator();
        for ( String[] h : hours ) {
            DataCalcAccumulator hour = new DataCalcAccumulator();
            for ( String v : h ) { hour.add(d(v)); all.add(d(v)); }
            day.merge(hour.getCount(), hour.getSum(), hour.getMin(), hour.getMax());
        }
        day.merge(0, null, null, null);
        assertEquals(all.getCount(), day.getCount());
        assertEquals(0, all.getSum().compareTo(day.getSum()));
        assertEquals(0, all.getMin().compareTo(day.getMin()));
        assertEquals(0, all.getMax().compareTo(day.getMax()));
        assertEquals(0, all.getAvg().compareTo(day.getAvg()));
        assertEquals(all.isIntegral(), day.isIntegral());
        assertFalse(day.isIntegral());
    }

    @Test
    public void testDistinct() {
        DataDistinctAccumulator a = new DataDistinctAccumulator(100);
        for ( String v : new String[]{ "A", "B", "A", "a", "B", null } ) a.add(v);
        assertEquals(3, a.getDistinct());
        assertEquals(5, a.getCount());
        assertFalse(a.isCapped());
        assertEquals(DataDistinctAccumulator.hash("badge-42"), DataDistinctAccumulator.hash("badge-42"));
        assertNotEquals(DataDistinctAccumulator.hash("badge-42"), DataDistinctAccumulator.hash("badge-43"));

        // Over the limit: known values still recognized, new ones not counted, flagged capped
        DataDistinctAccumulator c = new DataDistinctAccumulator(2);
        for ( String v : new String[]{ "1", "2", "3", "1", "4" } ) c.add(v);
        assertEquals(2, c.getDistinct());
        assertEquals(5, c.getCount());
        assertTrue(c.isCapped());

        // No collision on 200 000 different values
        DataDistinctAccumulator big = new DataDistinctAccumulator(1_000_000);
        for ( int i = 0 ; i < 200_000 ; i++ ) big.add("device-" + i);
        assertEquals(200_000, big.getDistinct());
    }

    @Test
    public void testFirstLastAnyOrder() {
        DataFirstLastAccumulator a = new DataFirstLastAccumulator();
        a.add(300, "c");
        a.add(100, "a");
        a.add(500, List.of("e1", "e2"));
        a.add(200, "b");
        assertEquals(4, a.getCount());
        assertEquals("a", a.getFirst());
        assertEquals(100, a.getFirstTimeMs());
        assertEquals(List.of("e1", "e2"), a.getLast());
        assertEquals(500, a.getLastTimeMs());

        // Equal times: first added stays first, last added becomes last
        DataFirstLastAccumulator t = new DataFirstLastAccumulator();
        t.add(100, "x");
        t.add(100, "y");
        assertEquals("x", t.getFirst());
        assertEquals("y", t.getLast());
    }

    @Test
    public void testFirstLastMerge() {
        DataFirstLastAccumulator day = new DataFirstLastAccumulator();
        day.merge(5000, 50, 5900, 59, 3);
        day.merge(1000, 10, 1900, 19, 2);
        day.merge(0, null, 0, null, 0);
        day.merge(3000, 30, 3900, 39, 4);
        assertEquals(9, day.getCount());
        assertEquals(10, day.getFirst());
        assertEquals(1000, day.getFirstTimeMs());
        assertEquals(59, day.getLast());
        assertEquals(5900, day.getLastTimeMs());
    }
}
