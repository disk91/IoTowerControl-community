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
package com.disk91.data.api.interfaces;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Data point", description = "One value of a field with its timestamp; for the aggregated resolutions, the " +
        "value of a period with optional details (absent when not relevant)")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DataPointResponseItf {

    @Schema(
            description = "Timestamp of the value (ms since epoch, UTC). Aggregated resolutions: real UTC start of the " +
                    "period (local hour / local day of the device), start of the segment for a compact field, time of " +
                    "the position for a track point",
            example = "1796904410000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long t;

    @Schema(
            description = "Value: number (integer / double), boolean, string, or array of them for an array field. " +
                    "Aggregated resolutions: value of the period according to the field aggregation (average for " +
                    "avg_min_max, sum, min, max, count, distinct count, first, last, increase for increase and counter, " +
                    "value of the segment for compact)",
            example = "21.5",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected Object v;

    @Schema(
            description = "Aggregated resolutions: end of the segment (compact values: real time of the last value of " +
                    "the segment; slot: end of the slot). Absent for a period value",
            example = "1796907410000",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Long to;

    @Schema(
            description = "Aggregated resolutions, avg_min_max fields: lowest value of the period",
            example = "19.5",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Object min;

    @Schema(
            description = "Aggregated resolutions, avg_min_max fields: highest value of the period",
            example = "23.0",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Object max;

    @Schema(
            description = "Aggregated resolutions: number of values received in the period / segment",
            example = "12",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Long n;

    @Schema(
            description = "Aggregated resolutions: true when the value is a lower bound (distinct count over its limit) " +
                    "or the dominant value of a slot (compact value changing too often)",
            example = "true",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Boolean approx;

    public DataPointResponseItf() {}

    public DataPointResponseItf(long t, Object v) {
        this.t = t;
        this.v = v;
    }

    // ==========================
    // Getters & Setters

    public long getT() {
        return t;
    }

    public void setT(long t) {
        this.t = t;
    }

    public Object getV() {
        return v;
    }

    public void setV(Object v) {
        this.v = v;
    }
    public Long getTo() {
        return to;
    }

    public void setTo(Long to) {
        this.to = to;
    }

    public Object getMin() {
        return min;
    }

    public void setMin(Object min) {
        this.min = min;
    }

    public Object getMax() {
        return max;
    }

    public void setMax(Object max) {
        this.max = max;
    }

    public Long getN() {
        return n;
    }

    public void setN(Long n) {
        this.n = n;
    }

    public Boolean getApprox() {
        return approx;
    }

    public void setApprox(Boolean approx) {
        this.approx = approx;
    }

}
