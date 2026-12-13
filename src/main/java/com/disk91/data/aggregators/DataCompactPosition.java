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
 * Compact summary of the positions of a device over a period: where it was and how it moved, so the detailed positions
 * can be removed without losing the information.
 *
 * - first / last position, number of positions;
 * - center (average position), bounding box, radius (largest distance to the center) and radius95 (95th percentile,
 *   without the outliers);
 * - distance travelled: a move counts only when it is longer than the movement threshold, max(stillRadius, 2 x the
 *   accuracy of the two positions): GPS noise and imprecise positions (network, Wi-Fi) are not counted as moves;
 * - still: radius95 within max(stillRadius, 2 x median accuracy);
 * - track: the positions where the device moved (threshold above), simplified (Douglas-Peucker) to at most maxTrack
 *   points, first and last kept.
 *
 * Positions out of range or at (0, 0) (no fix) are ignored. Distances in meters (haversine). Stateless, thread safe.
 */
public class DataCompactPosition {

    public static final String F_COUNT = "count";
    public static final String F_FIRST = "first";
    public static final String F_LAST = "last";
    public static final String F_CENTER = "center";
    public static final String F_BBOX = "bbox";
    public static final String F_RADIUS = "radius";
    public static final String F_RADIUS95 = "radius95";
    public static final String F_DISTANCE = "distance";
    public static final String F_STILL = "still";
    public static final String F_TRACK = "track";
    public static final String P_TIME = "t";
    public static final String P_LAT = "lat";
    public static final String P_LON = "lon";

    protected static final double EARTH_RADIUS_M = 6_371_008.8;

    /**
     * One position
     * @param timeMs - real time
     * @param lat - latitude (degrees)
     * @param lon - longitude (degrees)
     * @param accuracy - accuracy in meters, null when unknown
     */
    public record GeoPoint(long timeMs, double lat, double lon, Double accuracy) {

        public boolean isValid() {
            return Double.isFinite(lat) && Double.isFinite(lon) && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180
                    && !( lat == 0 && lon == 0 );
        }

        public double acc() {
            return ( accuracy != null && Double.isFinite(accuracy) && accuracy > 0 ) ? accuracy : 0;
        }
    }

    /**
     * Build the summary of the positions of a period
     * @param points - positions sorted by real time (oldest first)
     * @param stillRadiusM - radius under which the device is considered still (meters)
     * @param maxTrack - most points of the track (2 at least)
     * @return the summary, null without valid position
     */
    public static Document build(List<GeoPoint> points, double stillRadiusM, int maxTrack) {
        ArrayList<GeoPoint> pts = new ArrayList<>(points.size());
        for ( GeoPoint p : points ) if ( p != null && p.isValid() ) pts.add(p);
        if ( pts.isEmpty() ) return null;

        // Center and bounding box
        double sLat = 0, sLon = 0, minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
        for ( GeoPoint p : pts ) {
            sLat += p.lat();
            sLon += p.lon();
            minLat = Math.min(minLat, p.lat());
            maxLat = Math.max(maxLat, p.lat());
            minLon = Math.min(minLon, p.lon());
            maxLon = Math.max(maxLon, p.lon());
        }
        double cLat = sLat / pts.size();
        double cLon = sLon / pts.size();

        // Radius and radius95 from the center
        double[] d = new double[pts.size()];
        for ( int i = 0 ; i < pts.size() ; i++ ) d[i] = distance(cLat, cLon, pts.get(i).lat(), pts.get(i).lon());
        double[] sorted = d.clone();
        Arrays.sort(sorted);
        double radius = sorted[sorted.length - 1];
        double radius95 = sorted[(int) Math.min(sorted.length - 1, Math.ceil(0.95 * sorted.length) - 1)];

        // Moves above the movement threshold: distance and points of the track
        ArrayList<GeoPoint> moves = new ArrayList<>();
        GeoPoint anchor = pts.getFirst();
        moves.add(anchor);
        double travelled = 0;
        for ( int i = 1 ; i < pts.size() ; i++ ) {
            GeoPoint p = pts.get(i);
            double dist = distance(anchor.lat(), anchor.lon(), p.lat(), p.lon());
            if ( dist > threshold(stillRadiusM, anchor, p) ) {
                travelled += dist;
                anchor = p;
                moves.add(p);
            }
        }
        if ( moves.getLast() != pts.getLast() ) moves.add(pts.getLast());

        // Still when the positions stay within the threshold of their usual accuracy
        double[] accs = pts.stream().mapToDouble(GeoPoint::acc).filter(a -> a > 0).sorted().toArray();
        double medianAcc = ( accs.length > 0 ) ? accs[accs.length / 2] : 0;
        boolean still = radius95 <= Math.max(stillRadiusM, 2 * medianAcc);

        ArrayList<Object> track = new ArrayList<>();
        for ( GeoPoint p : simplify(moves, Math.max(2, maxTrack), stillRadiusM) ) {
            track.add(List.of(p.timeMs(), round(p.lat(), 7), round(p.lon(), 7)));
        }

        return new Document(F_COUNT, (long) pts.size())
                .append(F_FIRST, point(pts.getFirst()))
                .append(F_LAST, point(pts.getLast()))
                .append(F_CENTER, new Document(P_LAT, round(cLat, 7)).append(P_LON, round(cLon, 7)))
                .append(F_BBOX, new Document("minLat", minLat).append("minLon", minLon).append("maxLat", maxLat).append("maxLon", maxLon))
                .append(F_RADIUS, round(radius, 1))
                .append(F_RADIUS95, round(radius95, 1))
                .append(F_DISTANCE, round(travelled, 1))
                .append(F_STILL, still)
                .append(F_TRACK, track);
    }

    /**
     * Movement threshold between two positions: max(stillRadius, 2 x accuracy of each position)
     */
    public static double threshold(double stillRadiusM, GeoPoint a, GeoPoint b) {
        return Math.max(stillRadiusM, 2 * Math.max(a.acc(), b.acc()));
    }

    /**
     * Distance between two positions (haversine)
     * @return meters
     */
    public static double distance(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /**
     * Simplify a track to at most maxPoints points, first and last kept: Douglas-Peucker, always with a small tolerance
     * (stillRadius / 5: the points aligned with their neighbours are useless), then with a tolerance doubled until the
     * track is small enough, then a regular sampling if still too long
     */
    protected static List<GeoPoint> simplify(List<GeoPoint> pts, int maxPoints, double stillRadiusM) {
        if ( pts.size() <= 2 ) return pts;
        double tolerance = Math.max(1, stillRadiusM / 5);
        List<GeoPoint> r = douglasPeucker(pts, tolerance);
        for ( int i = 0 ; i < 24 && r.size() > maxPoints ; i++ ) {
            tolerance *= 2;
            r = douglasPeucker(pts, tolerance);
        }
        if ( r.size() <= maxPoints ) return r;
        ArrayList<GeoPoint> sampled = new ArrayList<>(maxPoints);
        for ( int i = 0 ; i < maxPoints ; i++ ) sampled.add(r.get((int) Math.round(i * ( r.size() - 1 ) / (double) ( maxPoints - 1 ))));
        return sampled;
    }

    protected static List<GeoPoint> douglasPeucker(List<GeoPoint> pts, double toleranceM) {
        boolean[] keep = new boolean[pts.size()];
        keep[0] = true;
        keep[pts.size() - 1] = true;
        ArrayDeque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{ 0, pts.size() - 1 });
        while ( !stack.isEmpty() ) {
            int[] s = stack.pop();
            double best = -1;
            int idx = -1;
            for ( int i = s[0] + 1 ; i < s[1] ; i++ ) {
                double dist = segmentDistance(pts.get(i), pts.get(s[0]), pts.get(s[1]));
                if ( dist > best ) {
                    best = dist;
                    idx = i;
                }
            }
            if ( idx > 0 && best > toleranceM ) {
                keep[idx] = true;
                stack.push(new int[]{ s[0], idx });
                stack.push(new int[]{ idx, s[1] });
            }
        }
        ArrayList<GeoPoint> r = new ArrayList<>();
        for ( int i = 0 ; i < pts.size() ; i++ ) if ( keep[i] ) r.add(pts.get(i));
        return r;
    }

    /**
     * Distance from a position to a segment, in a local plane projection (meters), accurate for the short segments of
     * a track
     */
    protected static double segmentDistance(GeoPoint p, GeoPoint a, GeoPoint b) {
        double k = Math.cos(Math.toRadians(a.lat())) * Math.PI / 180 * EARTH_RADIUS_M;
        double m = Math.PI / 180 * EARTH_RADIUS_M;
        double bx = ( b.lon() - a.lon() ) * k, by = ( b.lat() - a.lat() ) * m;
        double px = ( p.lon() - a.lon() ) * k, py = ( p.lat() - a.lat() ) * m;
        double len2 = bx * bx + by * by;
        double t = ( len2 == 0 ) ? 0 : Math.max(0, Math.min(1, ( px * bx + py * by ) / len2));
        double dx = px - t * bx, dy = py - t * by;
        return Math.sqrt(dx * dx + dy * dy);
    }

    protected static Document point(GeoPoint p) {
        return new Document(P_TIME, new Date(p.timeMs())).append(P_LAT, p.lat()).append(P_LON, p.lon());
    }

    protected static double round(double v, int decimals) {
        double f = Math.pow(10, decimals);
        return Math.round(v * f) / f;
    }
}
