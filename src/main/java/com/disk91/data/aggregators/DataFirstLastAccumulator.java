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

/**
 * First and last values of one device field over a period, by real time, whatever the order the values are added in.
 * The values are kept as stored (any type, arrays, encrypted or not): they are never decrypted. Built from the raw
 * values (add) or from the first / last values of shorter periods (merge, ex: the hours of a day).
 * On equal times, the first value added stays the first one and the last value added becomes the last one.
 * Not thread safe: one accumulator per device field, used by one job.
 */
public class DataFirstLastAccumulator {

    protected long count = 0;
    protected Object first = null;
    protected long firstTimeMs = 0;
    protected Object last = null;
    protected long lastTimeMs = 0;

    /**
     * Add a value
     * @param timeMs - real time of the value
     * @param value - value as stored
     */
    public void add(long timeMs, Object value) {
        merge(timeMs, value, timeMs, value, 1);
    }

    /**
     * Add the first and last values of a sub period
     * @param firstTimeMs - real time of the first value
     * @param first - first value
     * @param lastTimeMs - real time of the last value
     * @param last - last value
     * @param count - number of values of the sub period
     */
    public void merge(long firstTimeMs, Object first, long lastTimeMs, Object last, long count) {
        if ( count <= 0 ) return;
        if ( this.count == 0 || firstTimeMs < this.firstTimeMs ) {
            this.first = first;
            this.firstTimeMs = firstTimeMs;
        }
        if ( this.count == 0 || lastTimeMs >= this.lastTimeMs ) {
            this.last = last;
            this.lastTimeMs = lastTimeMs;
        }
        this.count += count;
    }

    // ==========================
    // Getters

    public long getCount() { return count; }
    public Object getFirst() { return first; }
    public long getFirstTimeMs() { return firstTimeMs; }
    public Object getLast() { return last; }
    public long getLastTimeMs() { return lastTimeMs; }
}
