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
package com.disk91.data.tests;

import com.disk91.data.api.interfaces.DataPointResponseItf;
import com.disk91.data.services.DataAggregatedQueryService;
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;

import java.util.List;
import java.util.Objects;

/**
 * Tools of the functional tests of the aggregated data query
 */
public final class DataQueryTestTools {

    private DataQueryTestTools() {}

    /**
     * Field description for a query without family
     */
    public static DevFamilyField field(String name, DeviceFamilyFieldType type, DeviceFamilyAggregation aggregation, boolean array) {
        DevFamilyField f = new DevFamilyField();
        f.setName(name);
        f.setType(type);
        f.setAggregation(aggregation);
        f.setIsArray(array);
        return f;
    }

    /**
     * Canonical form of a point: the number types are part of it (Long 0 differs from Double 0.0)
     */
    public static String canon(DataPointResponseItf p) {
        return p.getT() + "|" + typed(p.getV()) + "|" + p.getTo() + "|" + p.getN() + "|" + typed(p.getMin()) + "|" + typed(p.getMax()) + "|" + p.getApprox();
    }

    protected static String typed(Object v) {
        return ( v == null ) ? "null" : v.getClass().getSimpleName() + ":" + v;
    }

    /**
     * Compare the points of two results
     * @param a - first result
     * @param b - second result
     * @param names - fields to compare
     * @return null when identical, the first difference otherwise
     */
    public static String diff(DataAggregatedQueryService.Result a, DataAggregatedQueryService.Result b, List<String> names) {
        for ( String n : names ) {
            List<DataPointResponseItf> la = a.points().getOrDefault(n, List.of());
            List<DataPointResponseItf> lb = b.points().getOrDefault(n, List.of());
            if ( la.size() != lb.size() ) return n + ": " + la.size() + " points vs " + lb.size();
            for ( int i = 0 ; i < la.size() ; i++ ) {
                String ca = canon(la.get(i)), cb = canon(lb.get(i));
                if ( !Objects.equals(ca, cb) ) return n + "[" + i + "]: " + ca + " vs " + cb;
            }
        }
        return null;
    }

    /**
     * Number of points of the fields
     */
    public static int count(DataAggregatedQueryService.Result r, List<String> names) {
        int n = 0;
        for ( String x : names ) n += r.points().getOrDefault(x, List.of()).size();
        return n;
    }
}
