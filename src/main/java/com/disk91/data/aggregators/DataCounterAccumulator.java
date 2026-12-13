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

import org.bson.types.Decimal128;

import java.math.BigDecimal;

/**
 * Increase of a counter with possible resets, over the values of one device field sorted by time (oldest first).
 * The counter only grows; when a value is lower than the previous one, the counter has been reset (to 0 or to a lower
 * value) and started again: the increase is the sum, for each segment between two resets, of its maximum minus its
 * start (the last value before the period for the first segment, 0 for the following ones).
 * Example: previous 105, then 110, 120, 3, 10 = (120 - 105) + (10 - 0) = 25, one reset.
 * Without value before the period (first data of the counter), the first value is the start: the history of the
 * counter before its first data is unknown and is not counted.
 * Not thread safe: one accumulator per device field, used by one job.
 */
public class DataCounterAccumulator {

    protected BigDecimal previous;
    protected BigDecimal increase = BigDecimal.ZERO;
    protected long count = 0;
    protected long resets = 0;
    protected long lastTimeMs = 0;
    protected boolean integral = true;

    /**
     * Create the accumulator of one counter for a period
     * @param baseline - last value of the counter before the period, null when unknown
     */
    public DataCounterAccumulator(BigDecimal baseline) {
        this.previous = baseline;
        if ( baseline != null && !isIntegral(baseline) ) integral = false;
    }

    /**
     * Add the next value of the counter (values must be added in time order)
     * @param timeMs - real time of the value
     * @param value - counter value
     */
    public void add(long timeMs, BigDecimal value) {
        if ( value == null ) return;
        if ( !isIntegral(value) ) integral = false;
        if ( previous != null ) {
            if ( value.compareTo(previous) >= 0 ) {
                // Same segment, the counter grew since the previous value
                increase = increase.add(value.subtract(previous));
            } else {
                // Reset: a new segment starts from 0
                resets++;
                if ( value.signum() > 0 ) increase = increase.add(value);
            }
        }
        previous = value;
        lastTimeMs = timeMs;
        count++;
    }

    /**
     * Convert a stored value into a number
     * @param v - Integer, Long, Double, Decimal128 or numeric string (decrypted value)
     * @return the value, null when it is not a finite number
     */
    public static BigDecimal toDecimal(Object v) {
        try {
            return switch (v) {
                case Integer i -> BigDecimal.valueOf(i);
                case Long l -> BigDecimal.valueOf(l);
                case Double d -> ( d.isNaN() || d.isInfinite() ) ? null : BigDecimal.valueOf(d);
                case Float f -> ( f.isNaN() || f.isInfinite() ) ? null : BigDecimal.valueOf(f.doubleValue());
                case Decimal128 d -> d.isNaN() || d.isInfinite() ? null : d.bigDecimalValue();
                case BigDecimal b -> b;
                case String s -> new BigDecimal(s.trim());
                case null, default -> null;
            };
        } catch (NumberFormatException | ArithmeticException x) {
            return null;
        }
    }

    /**
     * Convert a result into the type stored: a long when all the values are integers, a double otherwise
     * @param v - result
     * @param integral - all the values were integers
     * @return Long or Double
     */
    public static Object toStored(BigDecimal v, boolean integral) {
        if ( v == null ) return null;
        if ( integral ) {
            try {
                return v.longValueExact();
            } catch (ArithmeticException ignored) {
                // Too large for a long, stored as a double
            }
        }
        return v.doubleValue();
    }

    /**
     * True when the value is written as an integer: a Long / Integer value, a decimal written without decimal part
     * ("12"). A Double is never integral (30.0 has a scale of 1): a decimal field keeps decimal results.
     * @param v - value
     * @return true when integral
     */
    public static boolean isIntegral(BigDecimal v) {
        return v.scale() <= 0;
    }

    // ==========================
    // Getters

    public BigDecimal getIncrease() { return increase; }
    public BigDecimal getLast() { return previous; }
    public long getCount() { return count; }
    public long getResets() { return resets; }
    public long getLastTimeMs() { return lastTimeMs; }
    public boolean isIntegral() { return integral; }
}
