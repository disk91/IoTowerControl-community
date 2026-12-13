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

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * Statistics of the numeric values of one device field over a period: count, sum, min, max and average. Built from the
 * raw values (add) or from the statistics of shorter periods (merge, ex: the hours of a day), with the same result.
 * The sum, min and max stay integers when all the values are integers; the average is a decimal value.
 * Not thread safe: one accumulator per device field, used by one job.
 */
public class DataCalcAccumulator {

    protected long count = 0;
    protected BigDecimal sum = BigDecimal.ZERO;
    protected BigDecimal min = null;
    protected BigDecimal max = null;
    protected boolean integral = true;

    /**
     * Add a value
     * @param v - value, ignored when null
     */
    public void add(BigDecimal v) {
        if ( v == null ) return;
        count++;
        sum = sum.add(v);
        if ( min == null || v.compareTo(min) < 0 ) min = v;
        if ( max == null || v.compareTo(max) > 0 ) max = v;
        if ( integral && !DataCounterAccumulator.isIntegral(v) ) integral = false;
    }

    /**
     * Add the statistics of a sub period
     * @param count - number of values of the sub period
     * @param sum - sum of the sub period
     * @param min - minimum of the sub period
     * @param max - maximum of the sub period
     */
    public void merge(long count, BigDecimal sum, BigDecimal min, BigDecimal max) {
        if ( count <= 0 || sum == null || min == null || max == null ) return;
        this.count += count;
        this.sum = this.sum.add(sum);
        if ( this.min == null || min.compareTo(this.min) < 0 ) this.min = min;
        if ( this.max == null || max.compareTo(this.max) > 0 ) this.max = max;
        if ( integral && !( DataCounterAccumulator.isIntegral(sum) && DataCounterAccumulator.isIntegral(min) && DataCounterAccumulator.isIntegral(max) ) ) {
            integral = false;
        }
    }

    /**
     * Average of the values
     * @return sum / count (16 significant digits), null without value
     */
    public BigDecimal getAvg() {
        if ( count == 0 ) return null;
        return sum.divide(BigDecimal.valueOf(count), MathContext.DECIMAL64);
    }

    // ==========================
    // Getters

    public long getCount() { return count; }
    public BigDecimal getSum() { return sum; }
    public BigDecimal getMin() { return min; }
    public BigDecimal getMax() { return max; }
    public boolean isIntegral() { return integral; }
}
