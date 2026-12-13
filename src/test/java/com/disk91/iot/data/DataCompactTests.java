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

import com.disk91.data.aggregators.DataCompactAggregator;
import com.disk91.data.aggregators.DataCompactPosition;
import com.disk91.data.aggregators.DataCompactValues;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import org.bson.Document;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class DataCompactTests {

    private static final long M = 60_000L;
    private static final long H = 3_600_000L;
    private static final long T0 = 1_000_000_000_000L - ( 1_000_000_000_000L % H );

    private static DataCompactValues.Point p(long t, String v) {
        return new DataCompactValues.Point(t, t, v, v);
    }

    @Test
    public void testValueChanges() {
        // open, open, closed, closed, open: three segments with first / last times and counts
        Document r = DataCompactValues.build(List.of(p(T0, "open"), p(T0 + 10 * M, "open"), p(T0 + 20 * M, "closed"),
                p(T0 + 30 * M, "closed"), p(T0 + 50 * M, "open")), T0, T0 + H, 2 * H, 60);
        assertEquals(5L, r.get(DataCompactValues.F_COUNT));
        assertEquals(DataCompactValues.MODE_CHANGES, r.get(DataCompactValues.F_MODE));
        List<Document> s = r.getList(DataCompactValues.F_SEGMENTS, Document.class);
        assertEquals(3, s.size());
        assertEquals("open", s.get(0).get(DataCompactValues.S_VALUE));
        assertEquals(new Date(T0), s.get(0).get(DataCompactValues.S_FROM));
        assertEquals(new Date(T0 + 10 * M), s.get(0).get(DataCompactValues.S_TO));
        assertEquals(2L, s.get(0).get(DataCompactValues.S_COUNT));
        assertEquals("closed", s.get(1).get(DataCompactValues.S_VALUE));
        assertEquals("open", r.get(DataCompactValues.F_LAST));
        assertEquals(new Date(T0 + 50 * M), r.get(DataCompactValues.F_LAST_TIME));
        assertNull(DataCompactValues.build(List.of(), T0, T0 + H, H, 60));
    }

    @Test
    public void testValueSilenceCut() {
        // Same value, silent for 3 hours: two segments
        Document r = DataCompactValues.build(List.of(p(T0, "on"), p(T0 + 3 * H, "on"), p(T0 + 3 * H + M, "on")), T0, T0 + 24 * H, 2 * H, 96);
        List<Document> s = r.getList(DataCompactValues.F_SEGMENTS, Document.class);
        assertEquals(2, s.size());
        assertEquals(1L, s.get(0).get(DataCompactValues.S_COUNT));
        assertEquals(2L, s.get(1).get(DataCompactValues.S_COUNT));
    }

    @Test
    public void testValueSlots() {
        // Value changing every 10 s over an hour (360 changes): 60 slots of 1 minute, bounded size
        ArrayList<DataCompactValues.Point> pts = new ArrayList<>();
        for ( int i = 0 ; i < 360 ; i++ ) {
            // In each minute: "a" held 40 s, "b" held 20 s -> "a" dominant
            int sec = i * 10;
            pts.add(p(T0 + sec * 1000L, ( sec % 60 ) < 40 ? "a" : "b"));
        }
        Document r = DataCompactValues.build(pts, T0, T0 + H, 2 * H, 60);
        assertEquals(DataCompactValues.MODE_SLOTS, r.get(DataCompactValues.F_MODE));
        assertEquals(M, r.get(DataCompactValues.F_SLOT_MS));
        List<Document> slots = r.getList(DataCompactValues.F_SLOTS, Document.class);
        assertEquals(60, slots.size());
        Document s1 = slots.get(1);
        assertEquals(new Date(T0 + M), s1.get(DataCompactValues.S_TIME));
        assertEquals("a", s1.get(DataCompactValues.S_VALUE));
        assertEquals(2L, s1.get(DataCompactValues.S_DISTINCT));
        // a->b inside the minute and b->a at its start
        assertEquals(2L, s1.get(DataCompactValues.S_CHANGES));
        assertEquals(360L, r.get(DataCompactValues.F_COUNT));
        assertEquals("b", r.get(DataCompactValues.F_LAST));
    }

    private static DataCompactPosition.GeoPoint g(long t, double lat, double lon, Double acc) {
        return new DataCompactPosition.GeoPoint(t, lat, lon, acc);
    }

    @Test
    public void testPositionStill() {
        // GPS noise of ~10 m around a point: still, no distance
        ArrayList<DataCompactPosition.GeoPoint> pts = new ArrayList<>();
        for ( int i = 0 ; i < 20 ; i++ ) pts.add(g(T0 + i * M, 48.8566 + ( i % 2 ) * 0.0001, 2.3522 - ( i % 3 ) * 0.0001, 5.0));
        pts.add(g(T0 + 30 * M, 0, 0, null));
        Document r = DataCompactPosition.build(pts, 50, 30);
        assertEquals(20L, r.get(DataCompactPosition.F_COUNT));
        assertEquals(true, r.get(DataCompactPosition.F_STILL));
        assertEquals(0.0, r.get(DataCompactPosition.F_DISTANCE));
        assertTrue(r.getDouble(DataCompactPosition.F_RADIUS) < 50);
        assertEquals(2, r.getList(DataCompactPosition.F_TRACK, Object.class).size());
        assertNull(DataCompactPosition.build(List.of(g(T0, 0, 0, null), g(T0, 95, 0, null)), 50, 30));
    }

    @Test
    public void testPositionMoving() {
        // 1 km north in 10 steps of 100 m: distance ~1000 m, not still
        ArrayList<DataCompactPosition.GeoPoint> pts = new ArrayList<>();
        for ( int i = 0 ; i <= 10 ; i++ ) pts.add(g(T0 + i * M, 45.0 + i * 0.000899322, 5.0, 3.0));
        Document r = DataCompactPosition.build(pts, 50, 30);
        assertEquals(false, r.get(DataCompactPosition.F_STILL));
        assertEquals(1000.0, r.getDouble(DataCompactPosition.F_DISTANCE), 2.0);
        // Straight line: the track keeps only its ends
        assertEquals(2, r.getList(DataCompactPosition.F_TRACK, Object.class).size());
        assertEquals(1000.0, DataCompactPosition.distance(45.0, 5.0, 45.00899322, 5.0), 1.0);

        // Same moves with an accuracy of 600 m (network position): threshold 1.2 km, the 1 km travelled is not a move
        ArrayList<DataCompactPosition.GeoPoint> imprecise = new ArrayList<>();
        for ( DataCompactPosition.GeoPoint p : pts ) imprecise.add(g(p.timeMs(), p.lat(), p.lon(), 600.0));
        Document ri = DataCompactPosition.build(imprecise, 50, 30);
        assertEquals(0.0, ri.getDouble(DataCompactPosition.F_DISTANCE));
        assertEquals(true, ri.get(DataCompactPosition.F_STILL));
        assertEquals(1200.0, DataCompactPosition.threshold(50, imprecise.get(0), imprecise.get(1)));
    }

    @Test
    public void testPositionTrackBounded() {
        // Zig-zag of 200 points 200 m apart: track limited to 30 points, first and last kept
        ArrayList<DataCompactPosition.GeoPoint> pts = new ArrayList<>();
        for ( int i = 0 ; i < 200 ; i++ ) pts.add(g(T0 + i * M, 45.0 + i * 0.0018, 5.0 + ( i % 2 ) * 0.0025, null));
        Document r = DataCompactPosition.build(pts, 50, 30);
        List<Object> track = r.getList(DataCompactPosition.F_TRACK, Object.class);
        assertTrue(track.size() <= 30 && track.size() >= 2);
        assertEquals(T0, ((List<?>) track.getFirst()).getFirst());
        assertEquals(T0 + 199 * M, ((List<?>) track.getLast()).getFirst());
    }

    private static DevFamilyField f(String name, DeviceFamilyFieldUnit unit, DeviceFamilyAggregation aggr) {
        DevFamilyField f = new DevFamilyField();
        f.setName(name);
        f.setUnit(unit);
        f.setAggregation(aggr);
        return f;
    }

    @Test
    public void testPairPositions() {
        DeviceFamilyAggregation c = DeviceFamilyAggregation.COMPACT;
        // One pair whatever the names, the single accuracy attached
        List<DataCompactAggregator.PositionSpec> r = DataCompactAggregator.pairPositions(List.of(
                f("y", DeviceFamilyFieldUnit.LATITUDE, c), f("x", DeviceFamilyFieldUnit.LONGITUDE, c), f("prec", DeviceFamilyFieldUnit.ACCURACY_METER, c)));
        assertEquals(List.of(new DataCompactAggregator.PositionSpec("y", "x", "prec")), r);
        // Two pairs by name
        r = DataCompactAggregator.pairPositions(List.of(
                f("gps_lat", DeviceFamilyFieldUnit.LATITUDE, c), f("home_latitude", DeviceFamilyFieldUnit.LATITUDE, c),
                f("home_longitude", DeviceFamilyFieldUnit.LONGITUDE, c), f("gps_lon", DeviceFamilyFieldUnit.LONGITUDE, c),
                f("gps_accuracy", DeviceFamilyFieldUnit.ACCURACY_METER, c)));
        assertEquals(2, r.size());
        assertTrue(r.contains(new DataCompactAggregator.PositionSpec("gps_lat", "gps_lon", "gps_accuracy")));
        assertTrue(r.contains(new DataCompactAggregator.PositionSpec("home_latitude", "home_longitude", null)));
        // Not compact: not a position
        assertTrue(DataCompactAggregator.pairPositions(List.of(
                f("lat", DeviceFamilyFieldUnit.LATITUDE, DeviceFamilyAggregation.NONE), f("lon", DeviceFamilyFieldUnit.LONGITUDE, c))).isEmpty());
    }
}
