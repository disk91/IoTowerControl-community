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

import com.disk91.data.interfaces.DataAggregationPeriod;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Aggregation recalculation accepted", description = "Periods queued for a recalculation, run asynchronously")
public class DataAggregationRecalculateResponseItf {

    @Schema(description = "Period type", example = "hour", requiredMode = Schema.RequiredMode.REQUIRED)
    protected DataAggregationPeriod period;

    @Schema(description = "Collection", example = "data_raw_counter", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String collection;

    @Schema(description = "Start of the first period recalculated (aggregation time)", example = "1796860800000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long fromMs;

    @Schema(description = "End of the last period recalculated, excluded (aggregation time). Can be after the requested end: " +
            "for an aggregator using the previous period (counter), the period following the range is recalculated too; " +
            "can be before it: the periods not yet aggregated are left to the scheduler", example = "1796950800000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long toMs;

    @Schema(description = "Periods queued", example = "25", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int periods;

    @Schema(description = "Periods already waiting for a recalculation (not queued twice)", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int alreadyPending;

    @Schema(description = "Days queued after the hours (hourly recalculation of days already aggregated)", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int days;

    // ==========================
    // Getters & Setters

    public DataAggregationPeriod getPeriod() { return period; }
    public void setPeriod(DataAggregationPeriod period) { this.period = period; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public long getFromMs() { return fromMs; }
    public void setFromMs(long fromMs) { this.fromMs = fromMs; }
    public long getToMs() { return toMs; }
    public void setToMs(long toMs) { this.toMs = toMs; }
    public int getPeriods() { return periods; }
    public void setPeriods(int periods) { this.periods = periods; }
    public int getAlreadyPending() { return alreadyPending; }
    public void setAlreadyPending(int alreadyPending) { this.alreadyPending = alreadyPending; }
    public int getDays() { return days; }
    public void setDays(int days) { this.days = days; }
}
