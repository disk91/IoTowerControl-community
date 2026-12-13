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
package com.disk91.data.mdb.entities;

import com.disk91.data.interfaces.DataAggregationJobStatus;
import com.disk91.data.interfaces.DataAggregationPeriod;
import com.disk91.data.interfaces.DataCollection;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Date;

/**
 * History of the aggregation jobs: one entry per aggregated period, created when the job starts, updated when it ends.
 * Removed by MongoDB after expireAt (data.aggr.history.days).
 */
@Document(collection = DataAggregationJob.COLLECTION)
public class DataAggregationJob {

    public static final String COLLECTION = "data_aggr_jobs";

    @Id
    protected String id;

    protected DataAggregationPeriod period;
    protected DataCollection collection;

    // Aggregated period (aggregation time): [periodStartMs, periodEndMs[
    protected long periodStartMs;
    protected long periodEndMs;

    protected DataAggregationJobStatus status;

    // The period had already been aggregated (a successful job exists in the history)
    protected boolean replay;

    // Recalculation of an aggregated period requested with the API (pending until run, the position is not changed)
    protected boolean recalc;

    // Login of the requester of a recalculation
    protected String requestedBy;

    // Instance id (configuration) and unique id of the run of this instance
    protected String instanceId;
    protected String runnerId;

    protected long startedMs;
    protected long endedMs;
    protected long durationMs;

    // Number of aggregated values stored
    protected long items;

    // Error slug or exception class, never a message with data
    protected String error;

    // TTL of the entry
    protected Date expireAt;

    // ==========================
    // Getters & Setters

    public boolean isRecalc() { return recalc; }
    public void setRecalc(boolean recalc) { this.recalc = recalc; }
    public String getRequestedBy() { return requestedBy; }
    public void setRequestedBy(String requestedBy) { this.requestedBy = requestedBy; }
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public DataAggregationPeriod getPeriod() { return period; }
    public void setPeriod(DataAggregationPeriod period) { this.period = period; }
    public DataCollection getCollection() { return collection; }
    public void setCollection(DataCollection collection) { this.collection = collection; }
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
    public String getRunnerId() { return runnerId; }
    public void setRunnerId(String runnerId) { this.runnerId = runnerId; }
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
    public Date getExpireAt() { return expireAt; }
    public void setExpireAt(Date expireAt) { this.expireAt = expireAt; }
}
