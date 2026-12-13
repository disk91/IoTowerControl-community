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
package com.disk91.data.interfaces;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Status of an aggregation job
 */
public enum DataAggregationJobStatus {
    PENDING("pending"),          // Recalculation requested, waiting for its turn
    RUNNING("running"),          // In progress
    SUCCESS("success"),          // Period aggregated
    FAILED("failed"),            // Aggregation error, the period will be retried
    ABORTED("aborted");          // Interrupted (instance stopped), the period will be done again

    private final String value;

    DataAggregationJobStatus(String value) {
        this.value = value;
    }

    /**
     * Get the external (JSON) representation of the status
     * @return the status as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Get a status from its external representation
     * @param value - pending, running, success, failed or aborted
     * @return the status, null when unknown
     */
    public static DataAggregationJobStatus fromValue(String value) {
        if ( value == null ) return null;
        for ( DataAggregationJobStatus s : values() ) if ( s.value.equalsIgnoreCase(value) ) return s;
        return null;
    }
}
