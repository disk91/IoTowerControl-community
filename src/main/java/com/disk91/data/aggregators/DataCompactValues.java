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
package com.disk91.data.aggregators;

import org.bson.Document;

import java.util.*;

/**
 * Compact history of the values of one device field over a period (values that can't be aggregated: states, modes,
 * texts, booleans, arrays). Only the changes are kept, as segments of the same value: first and last real time the
 * value was seen, number of values. A segment is cut when the device is silent longer than the silence delay (the
 * value is not supposed to continue while the device says nothing).
 *
 * At most maxSegments segments per period: beyond it (value changing too often) the period is cut in maxSegments fixed
 * slots of aggregation time, each slot keeps its dominant value (the value held the longest in the slot), its number
 * of changes and of distinct values: the size stays bounded and the changes over time stay visible.
 *
 * The values are compared with their clear key (decrypted for an encrypted field) and kept as stored (an encrypted
 * value stays encrypted). Stateless, thread safe.
 */
public class DataCompactValues {

    public static final String F_COUNT = "count";
    public static final String F_MODE = "mode";
    public static final String F_SEGMENTS = "segments";
    public static final String F_SLOTS = "slots";
    public static final String F_SLOT_MS = "slotMs";
    public static final String F_LAST = "last";
    public static final String F_LAST_TIME = "lastTime";
    public static final String MODE_CHANGES = "changes";
    public static final String MODE_SLOTS = "slots";

    // Segment fields
    public static final String S_VALUE = "v";
    public static final String S_FROM = "from";
    public static final String S_TO = "to";
    public static final String S_COUNT = "n";
    // Slot fields
    public static final String S_TIME = "t";
    public static final String S_CHANGES = "c";
    public static final String S_DISTINCT = "d";

    /**
     * One value of the field
     * @param timeMs - real time
     * @param aggrMs - aggregation time (local time of the device)
     * @param key - clear comparison key of the value
     * @param stored - value as stored (encrypted or not)
     */
    public record Point(long timeMs, long aggrMs, String key, Object stored) {}

    protected static class Segment {
        protected final String key;
        protected final Object stored;
        protected final long from;
        protected long to;
        protected long n = 1;

        protected Segment(Point p) {
            this.key = p.key();
            this.stored = p.stored();
            this.from = p.timeMs();
            this.to = p.timeMs();
        }
    }

    /**
     * Build the compact history of a field
     * @param points - values of the period, sorted by real time (oldest first), null keys ignored
     * @param periodFromMs - start of the period (aggregation time)
     * @param periodToMs - end of the period, excluded (aggregation time)
     * @param silenceMs - longest silence inside a segment
     * @param maxSegments - most segments kept, also the number of slots beyond it
     * @return the results (count, mode, segments or slots, last, lastTime), null without value
     */
    public static Document build(List<Point> points, long periodFromMs, long periodToMs, long silenceMs, int maxSegments) {
        ArrayList<Point> pts = new ArrayList<>(points.size());
        for ( Point p : points ) if ( p != null && p.key() != null ) pts.add(p);
        if ( pts.isEmpty() ) return null;
        Point last = pts.getLast();
        Document r = new Document(F_COUNT, (long) pts.size());

        // Segments of the same value, cut on a change or on a silence
        ArrayList<Segment> segments = new ArrayList<>();
        Segment cur = null;
        for ( Point p : pts ) {
            if ( cur != null && cur.key.equals(p.key()) && p.timeMs() - cur.to <= silenceMs ) {
                cur.to = p.timeMs();
                cur.n++;
            } else {
                cur = new Segment(p);
                segments.add(cur);
            }
        }

        int max = Math.max(1, maxSegments);
        if ( segments.size() <= max ) {
            ArrayList<Document> out = new ArrayList<>(segments.size());
            for ( Segment s : segments ) {
                out.add(new Document(S_VALUE, s.stored).append(S_FROM, new Date(s.from)).append(S_TO, new Date(s.to)).append(S_COUNT, s.n));
            }
            r.append(F_MODE, MODE_CHANGES).append(F_SEGMENTS, out);
        } else {
            long slotMs = Math.max(1, ( periodToMs - periodFromMs ) / max);
            r.append(F_MODE, MODE_SLOTS).append(F_SLOT_MS, slotMs).append(F_SLOTS, slots(pts, periodFromMs, periodToMs, silenceMs, slotMs, max));
        }
        return r.append(F_LAST, last.stored()).append(F_LAST_TIME, new Date(last.timeMs()));
    }

    /**
     * Fixed slots: each value is held from its time (aggregation time) to the next value, the silence delay or the end
     * of the period; the dominant value of a slot is the one held the longest
     */
    protected static List<Document> slots(List<Point> pts, long fromMs, long toMs, long silenceMs, long slotMs, int count) {
        ArrayList<HashMap<String, Long>> held = new ArrayList<>(count);
        ArrayList<HashMap<String, Object>> stored = new ArrayList<>(count);
        long[] changes = new long[count];
        for ( int i = 0 ; i < count ; i++ ) {
            held.add(null);
            stored.add(null);
        }
        String previous = null;
        for ( int i = 0 ; i < pts.size() ; i++ ) {
            Point p = pts.get(i);
            long a = Math.max(fromMs, Math.min(p.aggrMs(), toMs - 1));
            long end = Math.min(a + silenceMs, toMs);
            if ( i + 1 < pts.size() ) end = Math.min(end, Math.max(a, pts.get(i + 1).aggrMs()));
            // A value immediately replaced still counts in its slot
            end = Math.max(end, a + 1);
            int first = (int) Math.min(count - 1, ( a - fromMs ) / slotMs);
            if ( previous != null && !previous.equals(p.key()) ) changes[first]++;
            previous = p.key();
            for ( int s = first ; s < count ; s++ ) {
                long sFrom = fromMs + s * slotMs;
                long sTo = ( s == count - 1 ) ? toMs : sFrom + slotMs;
                long overlap = Math.min(end, sTo) - Math.max(a, sFrom);
                if ( overlap <= 0 ) {
                    if ( sFrom >= end ) break;
                    continue;
                }
                if ( held.get(s) == null ) {
                    held.set(s, new HashMap<>());
                    stored.set(s, new HashMap<>());
                }
                held.get(s).merge(p.key(), overlap, Long::sum);
                stored.get(s).putIfAbsent(p.key(), p.stored());
            }
        }
        ArrayList<Document> out = new ArrayList<>();
        for ( int s = 0 ; s < count ; s++ ) {
            HashMap<String, Long> h = held.get(s);
            if ( h == null ) continue;
            String dominant = null;
            long best = -1;
            for ( Map.Entry<String, Long> e : h.entrySet() ) {
                if ( e.getValue() > best || ( e.getValue() == best && e.getKey().compareTo(dominant) < 0 ) ) {
                    best = e.getValue();
                    dominant = e.getKey();
                }
            }
            out.add(new Document(S_TIME, new Date(fromMs + s * slotMs)).append(S_VALUE, stored.get(s).get(dominant))
                    .append(S_CHANGES, changes[s]).append(S_DISTINCT, (long) h.size()));
        }
        return out;
    }
}
