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
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Aggregation job type status", description = "Progress of the aggregation of one collection for one period type")
public class DataAggregationTypeStatusResponseItf {

    @Schema(description = "Period type: hour or day", example = "hour", requiredMode = Schema.RequiredMode.REQUIRED)
    protected DataAggregationPeriod period;

    @Schema(description = "Collection (non aggregated data collection name)", example = "data_raw_calc", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String collection;

    @Schema(description = "State: ok, late (behind the expected position by more than the tolerance), failing (last job failed), " +
            "waiting (aggregator registered, not yet started), idle (no aggregator for this collection)", example = "ok", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String state;

    @Schema(description = "An aggregator exists for this collection", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean aggregator;

    @Schema(description = "Several periods of the collection can be aggregated in parallel", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean parallelizable;

    @Schema(description = "Position: start of the last aggregated period (aggregation time, ms since epoch), null when not started", example = "1797066000000", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected Long positionMs;

    @Schema(description = "Start of the last period that can be aggregated now (expected position)", example = "1797066000000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long expectedMs;

    @Schema(description = "Delay behind the expected position (ms), 0 when on time", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long lagMs;

    @Schema(description = "Number of periods to aggregate to reach the expected position", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long lagPeriods;

    @Schema(description = "Behind the expected position by more than the tolerance (data.aggr.late.tolerance.minutes)", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean late;

    @Schema(description = "Number of jobs running, all the instances", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int running;

    @Schema(description = "Number of recalculation jobs waiting", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int pending;

    @Schema(description = "Status of the last job, null without job in the history", example = "success", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected DataAggregationJobStatus lastStatus;

    @Schema(description = "Error of the last job when it failed", example = "data-aggr-target-store-failed", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String lastError;

    @Schema(description = "End of the last successful job (ms since epoch), null when none in the history", example = "1797116401250", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected Long lastSuccessMs;

    @Schema(description = "End of the last failed job (ms since epoch), null when none in the history", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected Long lastFailureMs;

    @Schema(description = "Successful jobs in the history", example = "720", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long successCount;

    @Schema(description = "Failed jobs in the history", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long failureCount;

    @Schema(description = "Average duration of the successful jobs in the history (ms), null when none", example = "1250", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected Long avgDurationMs;

    @Schema(description = "Instance handling this job type (lock owner), null when none", example = "itc-1", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String instanceId;

    // ==========================
    // Getters & Setters

    public DataAggregationPeriod getPeriod() { return period; }
    public void setPeriod(DataAggregationPeriod period) { this.period = period; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public boolean isAggregator() { return aggregator; }
    public void setAggregator(boolean aggregator) { this.aggregator = aggregator; }
    public boolean isParallelizable() { return parallelizable; }
    public void setParallelizable(boolean parallelizable) { this.parallelizable = parallelizable; }
    public Long getPositionMs() { return positionMs; }
    public void setPositionMs(Long positionMs) { this.positionMs = positionMs; }
    public long getExpectedMs() { return expectedMs; }
    public void setExpectedMs(long expectedMs) { this.expectedMs = expectedMs; }
    public long getLagMs() { return lagMs; }
    public void setLagMs(long lagMs) { this.lagMs = lagMs; }
    public long getLagPeriods() { return lagPeriods; }
    public void setLagPeriods(long lagPeriods) { this.lagPeriods = lagPeriods; }
    public boolean isLate() { return late; }
    public void setLate(boolean late) { this.late = late; }
    public int getPending() { return pending; }
    public void setPending(int pending) { this.pending = pending; }
    public int getRunning() { return running; }
    public void setRunning(int running) { this.running = running; }
    public DataAggregationJobStatus getLastStatus() { return lastStatus; }
    public void setLastStatus(DataAggregationJobStatus lastStatus) { this.lastStatus = lastStatus; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public Long getLastSuccessMs() { return lastSuccessMs; }
    public void setLastSuccessMs(Long lastSuccessMs) { this.lastSuccessMs = lastSuccessMs; }
    public Long getLastFailureMs() { return lastFailureMs; }
    public void setLastFailureMs(Long lastFailureMs) { this.lastFailureMs = lastFailureMs; }
    public long getSuccessCount() { return successCount; }
    public void setSuccessCount(long successCount) { this.successCount = successCount; }
    public long getFailureCount() { return failureCount; }
    public void setFailureCount(long failureCount) { this.failureCount = failureCount; }
    public Long getAvgDurationMs() { return avgDurationMs; }
    public void setAvgDurationMs(Long avgDurationMs) { this.avgDurationMs = avgDurationMs; }
    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }
}
