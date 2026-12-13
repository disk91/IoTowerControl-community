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

import java.nio.charset.StandardCharsets;
import java.util.HashSet;

/**
 * Distinct values of one device field over a period. The values are kept as 64 bits hashes of their clear form (a
 * text of any length costs the same memory, a collision is negligible below millions of values), at most maxValues
 * per field: beyond it the distinct count is a lower bound (capped).
 * Not thread safe: one accumulator per device field, used by one job.
 */
public class DataDistinctAccumulator {

    protected final int maxValues;
    protected final HashSet<Long> hashes = new HashSet<>();
    protected long count = 0;
    protected boolean capped = false;

    /**
     * Create the accumulator of one device field for a period
     * @param maxValues - most distinct values kept (memory protection), 1 at least
     */
    public DataDistinctAccumulator(int maxValues) {
        this.maxValues = Math.max(1, maxValues);
    }

    /**
     * Add a value
     * @param clear - clear form of the value (decrypted for an encrypted field), ignored when null
     */
    public void add(String clear) {
        if ( clear == null ) return;
        count++;
        long h = hash(clear);
        if ( hashes.contains(h) ) return;
        if ( hashes.size() >= maxValues ) {
            // Memory protection: the next distinct values are no longer counted
            capped = true;
            return;
        }
        hashes.add(h);
    }

    /**
     * 64 bits hash of a value: FNV-1a over the UTF-8 bytes, mixed with the MurmurHash3 finalizer
     * @param v - clear value
     * @return the hash
     */
    public static long hash(String v) {
        long h = 0xcbf29ce484222325L;
        for ( byte b : v.getBytes(StandardCharsets.UTF_8) ) {
            h ^= ( b & 0xff );
            h *= 0x100000001b3L;
        }
        h ^= h >>> 33;
        h *= 0xff51afd7ed558ccdL;
        h ^= h >>> 33;
        h *= 0xc4ceb9fe1a85ec53L;
        h ^= h >>> 33;
        return h;
    }

    // ==========================
    // Getters

    public long getDistinct() { return hashes.size(); }
    public long getCount() { return count; }
    public boolean isCapped() { return capped; }
}
