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

import java.util.ArrayList;
import java.util.List;

@Tag(name = "Aggregation status", description = "Overall state of the aggregations, for a quick display, with the detail per job type")
public class DataAggregationStatusResponseItf {

    @Schema(description = "Everything is fine: no job type late or failing", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean ok;

    @Schema(description = "Overall state, the worst of the job types: ok, late, failing, idle (no aggregator), disabled " +
            "(aggregations disabled or target not available)", example = "ok", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String state;

    @Schema(description = "Time of the status (ms since epoch)", example = "1797116400000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long nowMs;

    @Schema(description = "Target of the aggregated values", example = "mongo", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String target;

    @Schema(description = "Delay after the end of a local hour before it is aggregated (ms): largest timezone shift + margin", example = "44100000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long readyDelayMs;

    @Schema(description = "Largest delay of the job types behind their expected position (ms)", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long maxLagMs;

    @Schema(description = "Number of jobs running, all the instances", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int running;

    @Schema(description = "Number of recalculation jobs waiting, all the job types", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int pending;

    @Schema(description = "Jobs running, all the instances", requiredMode = Schema.RequiredMode.REQUIRED)
    protected List<DataAggregationJobResponseItf> runningJobs = new ArrayList<>();

    @Schema(description = "Detail per job type (period, collection), hourly first", requiredMode = Schema.RequiredMode.REQUIRED)
    protected List<DataAggregationTypeStatusResponseItf> types = new ArrayList<>();

    // ==========================
    // Getters & Setters

    public boolean isOk() { return ok; }
    public void setOk(boolean ok) { this.ok = ok; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public long getNowMs() { return nowMs; }
    public void setNowMs(long nowMs) { this.nowMs = nowMs; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public long getReadyDelayMs() { return readyDelayMs; }
    public void setReadyDelayMs(long readyDelayMs) { this.readyDelayMs = readyDelayMs; }
    public long getMaxLagMs() { return maxLagMs; }
    public void setMaxLagMs(long maxLagMs) { this.maxLagMs = maxLagMs; }
    public int getPending() { return pending; }
    public void setPending(int pending) { this.pending = pending; }
    public int getRunning() { return running; }
    public void setRunning(int running) { this.running = running; }
    public List<DataAggregationJobResponseItf> getRunningJobs() { return runningJobs; }
    public void setRunningJobs(List<DataAggregationJobResponseItf> runningJobs) { this.runningJobs = runningJobs; }
    public List<DataAggregationTypeStatusResponseItf> getTypes() { return types; }
    public void setTypes(List<DataAggregationTypeStatusResponseItf> types) { this.types = types; }
}
