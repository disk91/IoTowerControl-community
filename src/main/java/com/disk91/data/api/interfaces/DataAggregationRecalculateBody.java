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

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Aggregation recalculation request", description = "Periods of a job type to aggregate again, the position is not changed")
public class DataAggregationRecalculateBody {

    @Schema(description = "Period type: hour (hours, then the days containing them) or day", example = "hour", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String period;

    @Schema(description = "Collection of the non aggregated values", example = "data_raw_counter", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String collection;

    @Schema(description = "Start of the range (ms since epoch, aggregation time), rounded down to the period, included", example = "1796860800000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected Long fromMs;

    @Schema(description = "End of the range (ms since epoch, aggregation time), rounded up to the period, excluded", example = "1796947200000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected Long toMs;

    // ==========================
    // Getters & Setters

    public String getPeriod() { return period; }
    public void setPeriod(String period) { this.period = period; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public Long getFromMs() { return fromMs; }
    public void setFromMs(Long fromMs) { this.fromMs = fromMs; }
    public Long getToMs() { return toMs; }
    public void setToMs(Long toMs) { this.toMs = toMs; }
}
