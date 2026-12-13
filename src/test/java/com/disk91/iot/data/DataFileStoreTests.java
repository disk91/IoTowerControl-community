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

import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.data.interfaces.DataAggregatedValue;
import com.disk91.data.interfaces.DataAggregationClock;
import com.disk91.data.interfaces.DataAggregationPeriod;
import com.disk91.data.interfaces.DataCollection;
import com.disk91.data.services.DataAggregationArchiveService;
import com.disk91.data.services.DataFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DataFileStoreTests {

    @TempDir
    Path tmp;

    private DataFileStore store() {
        DataFileStore s = new DataFileStore();
        assertTrue(s.setRoot(tmp));
        return s;
    }

    @Test
    public void testLayout() throws Exception {
        DataFileStore s = store();
        Path f = s.file("6b2c1f0e8a1d4c3b2a190807", DataCollection.FIRST_LAST, DataAggregationPeriod.HOUR, YearMonth.of(2026, 3));
        Path rel = tmp.toAbsolutePath().normalize().relativize(f);
        // aggr/{h1}/{h2}/{device}/{method}/{period}/{yyyy}/{yyyy-mm}.jsonl.gz
        assertEquals(8, rel.getNameCount());
        assertEquals("aggr", rel.getName(0).toString());
        assertTrue(rel.getName(1).toString().matches("[0-9a-f]{2}") && rel.getName(2).toString().matches("[0-9a-f]{2}"));
        assertEquals("6b2c1f0e8a1d4c3b2a190807", rel.getName(3).toString());
        assertEquals("first_last", rel.getName(4).toString());
        assertEquals("hour", rel.getName(5).toString());
        assertEquals("2026", rel.getName(6).toString());
        assertEquals("2026-03.jsonl.gz", rel.getName(7).toString());
        // Devices created at the same time (same id prefix) are spread over the directories
        assertNotEquals(s.deviceDir("6b2c1f0e8a1d4c3b2a190807").getParent(), s.deviceDir("6b2c1f0e8a1d4c3b2a190808").getParent());
        assertEquals("calc", DataFileStore.method(DataCollection.CALCULATION));
        assertEquals("count_distinct", DataFileStore.method(DataCollection.COUNT_DISTINCT));
    }

    @Test
    public void testInvalidDevice() {
        DataFileStore s = store();
        for ( String id : new String[]{ "../etc", "a/b", "", "x".repeat(65), null } ) {
            ITParseException x = assertThrows(ITParseException.class, () -> s.deviceDir(id));
            assertEquals("data-aggr-file-device-invalid", x.getMessage());
        }
    }

    @Test
    public void testWriteRead() throws Exception {
        DataFileStore s = store();
        YearMonth m = YearMonth.of(2026, 3);
        long t = DataFileStore.monthStartMs(m);
        ArrayList<DataAggregatedValue> v = new ArrayList<>();
        // Written out of order: sorted by time then name in the file
        v.add(DataAggregatedValue.of("dev1", "temp", t + 3_600_000L).with("count", 4L).with("avg", 21.5).with("enc", "ab=="));
        v.add(DataAggregatedValue.of("dev1", "hum", t).with("count", 2L).with("min", 40L).with("lastTime", new Date(t + 60_000L)));
        v.add(DataAggregatedValue.of("dev1", "temp", t).with("count", 1L).with("tags", List.of("a", "b")));
        assertEquals(3, s.write("dev1", DataCollection.CALCULATION, DataAggregationPeriod.HOUR, m, v));
        Path f = s.file("dev1", DataCollection.CALCULATION, DataAggregationPeriod.HOUR, m);
        assertTrue(Files.isRegularFile(f));
        try ( var l = Files.list(f.getParent()) ) {
            assertEquals(1, l.count(), "no temporary file left");
        }

        ArrayList<DataAggregatedValue> r = new ArrayList<>();
        assertTrue(s.read("dev1", DataCollection.CALCULATION, DataAggregationPeriod.HOUR, m, r::add));
        assertEquals(3, r.size());
        assertEquals("hum", r.get(0).getName());
        assertEquals("temp", r.get(1).getName());
        assertEquals(t + 3_600_000L, r.get(2).getTimeMs());
        // Types kept (extended JSON): long, double, date, string, array
        assertEquals(4L, r.get(2).getValues().get("count"));
        assertEquals(21.5, r.get(2).getValues().get("avg"));
        assertEquals("ab==", r.get(2).getValues().get("enc"));
        assertEquals(new Date(t + 60_000L), r.get(0).getValues().get("lastTime"));
        assertEquals(List.of("a", "b"), r.get(1).getValues().get("tags"));
        assertEquals("dev1", r.get(0).getDeviceId());

        // Range read: only the values in the range, missing months ignored
        ArrayList<DataAggregatedValue> range = new ArrayList<>();
        s.read("dev1", DataCollection.CALCULATION, DataAggregationPeriod.HOUR, t - 86_400_000L * 40, t + 1, range::add);
        assertEquals(2, range.size());
        assertFalse(s.read("dev2", DataCollection.CALCULATION, DataAggregationPeriod.HOUR, m, r::add));
        assertEquals(List.of("dev1"), s.devicesWith(DataCollection.CALCULATION, DataAggregationPeriod.HOUR, m));
        assertTrue(s.devicesWith(DataCollection.CALCULATION, DataAggregationPeriod.DAY, m).isEmpty());

        // Replaced by a new write
        s.write("dev1", DataCollection.CALCULATION, DataAggregationPeriod.HOUR, m, List.of(v.getFirst()));
        r.clear();
        s.read("dev1", DataCollection.CALCULATION, DataAggregationPeriod.HOUR, m, r::add);
        assertEquals(1, r.size());
    }

    @Test
    public void testPurge() throws Exception {
        DataFileStore s = store();
        for ( YearMonth m : List.of(YearMonth.of(2015, 12), YearMonth.of(2016, 1), YearMonth.of(2016, 2)) ) {
            s.write("dev1", DataCollection.COUNT, DataAggregationPeriod.HOUR, m, List.of(DataAggregatedValue.of("dev1", "n", DataFileStore.monthStartMs(m)).with("count", 1L)));
            s.write("dev1", DataCollection.COUNT, DataAggregationPeriod.DAY, m, List.of(DataAggregatedValue.of("dev1", "n", DataFileStore.monthStartMs(m)).with("count", 1L)));
        }
        assertEquals(2, s.purge(DataAggregationPeriod.HOUR, YearMonth.of(2016, 2)));
        assertFalse(Files.exists(s.file("dev1", DataCollection.COUNT, DataAggregationPeriod.HOUR, YearMonth.of(2015, 12)).getParent()), "empty year directory removed");
        assertTrue(Files.exists(s.file("dev1", DataCollection.COUNT, DataAggregationPeriod.HOUR, YearMonth.of(2016, 2))));
        assertTrue(Files.exists(s.file("dev1", DataCollection.COUNT, DataAggregationPeriod.DAY, YearMonth.of(2015, 12))), "other period kept");
        assertEquals(3, s.purge(DataAggregationPeriod.DAY, YearMonth.of(2017, 1)));
        assertEquals(1, s.deleteDevice("dev1"));
        assertFalse(Files.exists(s.deviceDir("dev1")));
    }

    @Test
    public void testExportReadiness() {
        YearMonth m = YearMonth.of(2026, 3);
        long end = DataFileStore.monthStartMs(m.plusMonths(1));
        long D = DataAggregationClock.DAY_MS;
        // Hours up to the first hour of the next month, days up to the last day of the month + 2 days
        assertTrue(DataAggregationArchiveService.isComplete(m, end, end + D, 2));
        assertFalse(DataAggregationArchiveService.isComplete(m, end - 3_600_000L, end + D, 2), "first hour of the next month not aggregated");
        assertFalse(DataAggregationArchiveService.isComplete(m, end, end, 2), "export delay not reached");
        assertTrue(DataAggregationArchiveService.isComplete(m, end, end - D, 0), "no delay: last day of the month aggregated");
        assertEquals(YearMonth.of(2026, 3), DataFileStore.monthOf(end - 1));
    }
}
