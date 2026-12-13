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

import com.disk91.data.interfaces.DataAggregationJobStatus;
import com.disk91.data.interfaces.DataAggregationPeriod;
import com.disk91.data.mdb.entities.DataAggregationJob;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Aggregation job", description = "One execution of an aggregation job: one period of one collection")
public class DataAggregationJobResponseItf {

    @Schema(description = "Job id", example = "6b1e8a153423fe00473a5b51", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String id;

    @Schema(description = "Period type: hour or day", example = "hour", requiredMode = Schema.RequiredMode.REQUIRED)
    protected DataAggregationPeriod period;

    @Schema(description = "Aggregated collection (non aggregated data collection name)", example = "data_raw_calc", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String collection;

    @Schema(description = "Start of the aggregated period, included (aggregation time: local time of the devices as UTC, ms since epoch)", example = "1797066000000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long periodStartMs;

    @Schema(description = "End of the aggregated period, excluded (ms since epoch)", example = "1797069600000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long periodEndMs;

    @Schema(description = "Status: pending (recalculation waiting), running, success, failed (retried later), aborted (instance stopped, done again)", example = "success", requiredMode = Schema.RequiredMode.REQUIRED)
    protected DataAggregationJobStatus status;

    @Schema(description = "The period had already been aggregated (replay)", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean replay;

    @Schema(description = "Recalculation requested with the API (the position is not changed)", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean recalc;

    @Schema(description = "Instance running the job", example = "itc-1", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String instanceId;

    @Schema(description = "Job start (ms since epoch)", example = "1797116400000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long startedMs;

    @Schema(description = "Job end (ms since epoch), 0 when running", example = "1797116401250", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long endedMs;

    @Schema(description = "Duration of the job (ms)", example = "1250", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long durationMs;

    @Schema(description = "Number of aggregated values stored", example = "12500", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long items;

    @Schema(description = "Error slug (or error type) of a failed job, null otherwise", example = "data-aggr-target-store-failed", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String error;

    /**
     * Build the response from a history entry
     * @param j - history entry
     * @return the response
     */
    public static DataAggregationJobResponseItf from(DataAggregationJob j) {
        DataAggregationJobResponseItf r = new DataAggregationJobResponseItf();
        r.id = j.getId();
        r.period = j.getPeriod();
        r.collection = ( j.getCollection() != null ) ? j.getCollection().getCollectionName() : null;
        r.periodStartMs = j.getPeriodStartMs();
        r.periodEndMs = j.getPeriodEndMs();
        r.status = j.getStatus();
        r.replay = j.isReplay();
        r.recalc = j.isRecalc();
        r.instanceId = j.getInstanceId();
        r.startedMs = j.getStartedMs();
        r.endedMs = j.getEndedMs();
        r.durationMs = j.getDurationMs();
        r.items = j.getItems();
        r.error = j.getError();
        return r;
    }

    // ==========================
    // Getters & Setters

    public boolean isRecalc() { return recalc; }
    public void setRecalc(boolean recalc) { this.recalc = recalc; }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public DataAggregationPeriod getPeriod() { return period; }
    public void setPeriod(DataAggregationPeriod period) { this.period = period; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public long getPeriodStartMs() { return periodStartMs; }
    public void setPeriodStartMs(long periodStartMs) { this.periodStartMs = periodStartMs; }
    public long getPeriodEndMs() { return periodEndMs; }
    public void setPeriodEndMs(long periodEndMs) { this.periodEndMs = periodEndMs; }
    public DataAggregationJobStatus getStatus() { return status; }
    public void setStatus(DataAggregationJobStatus status) { this.status = status; }
    public boolean isReplay() { return replay; }
    public void setReplay(boolean replay) { this.replay = replay; }
    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }
    public long getStartedMs() { return startedMs; }
    public void setStartedMs(long startedMs) { this.startedMs = startedMs; }
    public long getEndedMs() { return endedMs; }
    public void setEndedMs(long endedMs) { this.endedMs = endedMs; }
    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
    public long getItems() { return items; }
    public void setItems(long items) { this.items = items; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
}
