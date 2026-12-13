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

@Tag(name = "Aggregation replay request", description = "Aggregate again the periods of a collection from a date")
public class DataAggregationReplayBody {

    @Schema(description = "Period type: hour or day. Replaying hours also replays the days containing them", example = "hour", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String period;

    @Schema(description = "Collection (non aggregated data collection name)", example = "data_raw_calc", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String collection;

    @Schema(description = "First period to aggregate again (aggregation time, ms since epoch), aligned down on the period. Must be at or before the current position", example = "1797033600000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected Long fromMs;

    // ==========================
    // Getters & Setters

    public String getPeriod() { return period; }
    public void setPeriod(String period) { this.period = period; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public Long getFromMs() { return fromMs; }
    public void setFromMs(Long fromMs) { this.fromMs = fromMs; }
}
