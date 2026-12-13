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
package com.disk91.data.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource(value = {"file:configuration/data.properties"}, ignoreResourceNotFound = true)
public class DataConfig {

    // ----------------------------------------------
    // Decoded data processor
    // ----------------------------------------------

    @Value("${data.decoded.processor.enable:true}")
    protected boolean dataDecodedProcessorEnable;
    public boolean isDataDecodedProcessorEnable() {
        return dataDecodedProcessorEnable;
    }

    @Value("${data.decoded.max.size:65536}")
    protected int dataDecodedMaxSize;
    public int getDataDecodedMaxSize() {
        return dataDecodedMaxSize;
    }

    @Value("${data.string.max.length:1024}")
    protected int dataStringMaxLength;
    public int getDataStringMaxLength() {
        return dataStringMaxLength;
    }

    @Value("${data.array.max.size:256}")
    protected int dataArrayMaxSize;
    public int getDataArrayMaxSize() {
        return dataArrayMaxSize;
    }

    @Value("${data.time.future.tolerance.ms:300000}")
    protected long dataTimeFutureToleranceMs;
    public long getDataTimeFutureToleranceMs() {
        return dataTimeFutureToleranceMs;
    }

    // ----------------------------------------------
    // Data query
    // ----------------------------------------------

    @Value("${data.query.raw.max.hours:72}")
    protected int dataQueryRawMaxHours;
    public int getDataQueryRawMaxHours() {
        return dataQueryRawMaxHours;
    }

    @Value("${data.query.default.hours:24}")
    protected int dataQueryDefaultHours;
    public int getDataQueryDefaultHours() {
        return dataQueryDefaultHours;
    }

    @Value("${data.query.hour.max.days:31}")
    protected int dataQueryHourMaxDays;
    public int getDataQueryHourMaxDays() {
        return dataQueryHourMaxDays;
    }

    @Value("${data.query.live.max.hours:168}")
    protected int dataQueryLiveMaxHours;
    public int getDataQueryLiveMaxHours() {
        return dataQueryLiveMaxHours;
    }

    @Value("${data.query.max.values:20000}")
    protected int dataQueryMaxValues;
    public int getDataQueryMaxValues() {
        return dataQueryMaxValues;
    }

    // ----------------------------------------------
    // Time series storage

    @Value("${data.raw.bucket.span.hours:24}")
    protected int dataRawBucketSpanHours;
    public int getDataRawBucketSpanHours() {
        return dataRawBucketSpanHours;
    }

    @Value("${data.raw.retention.days:0}")
    protected int dataRawRetentionDays;
    public int getDataRawRetentionDays() {
        return dataRawRetentionDays;
    }

    @Value("${data.store.read.max.values:100000}")
    protected int dataStoreReadMaxValues;
    public int getDataStoreReadMaxValues() {
        return dataStoreReadMaxValues;
    }

    @Value("${data.query.max.fields:50}")
    protected int dataQueryMaxFields;
    public int getDataQueryMaxFields() {
        return dataQueryMaxFields;
    }

    // ----------------------------------------------
    // Aggregation framework

    @Value("${data.aggr.enabled:true}")
    protected boolean dataAggrEnabled;
    public boolean isDataAggrEnabled() {
        return dataAggrEnabled;
    }

    @Value("${data.aggr.target:mongo}")
    protected String dataAggrTarget;
    public String getDataAggrTarget() {
        return dataAggrTarget;
    }

    @Value("${data.aggr.check.ms:60000}")
    protected long dataAggrCheckMs;
    public long getDataAggrCheckMs() {
        return dataAggrCheckMs;
    }

    @Value("${data.aggr.parallel.max:2}")
    protected int dataAggrParallelMax;
    public int getDataAggrParallelMax() {
        return dataAggrParallelMax;
    }

    @Value("${data.aggr.parallel.per.collection:2}")
    protected int dataAggrParallelPerCollection;
    public int getDataAggrParallelPerCollection() {
        return dataAggrParallelPerCollection;
    }

    @Value("${data.aggr.timezone.max.behind.hours:12}")
    protected int dataAggrTimezoneMaxBehindHours;
    public int getDataAggrTimezoneMaxBehindHours() {
        return dataAggrTimezoneMaxBehindHours;
    }

    @Value("${data.aggr.ready.margin.minutes:15}")
    protected int dataAggrReadyMarginMinutes;
    public int getDataAggrReadyMarginMinutes() {
        return dataAggrReadyMarginMinutes;
    }

    @Value("${data.aggr.ready.min.age.hours:48}")
    protected int dataAggrReadyMinAgeHours;
    public int getDataAggrReadyMinAgeHours() {
        return dataAggrReadyMinAgeHours;
    }

    @Value("${data.aggr.counter.lookback.hours:168}")
    protected int dataAggrCounterLookbackHours;
    public int getDataAggrCounterLookbackHours() {
        return dataAggrCounterLookbackHours;
    }

    @Value("${data.aggr.compact.silence.minutes:120}")
    protected int dataAggrCompactSilenceMinutes;
    public int getDataAggrCompactSilenceMinutes() {
        return dataAggrCompactSilenceMinutes;
    }

    @Value("${data.aggr.compact.max.segments.hour:60}")
    protected int dataAggrCompactMaxSegmentsHour;
    public int getDataAggrCompactMaxSegmentsHour() {
        return dataAggrCompactMaxSegmentsHour;
    }

    @Value("${data.aggr.compact.max.segments.day:96}")
    protected int dataAggrCompactMaxSegmentsDay;
    public int getDataAggrCompactMaxSegmentsDay() {
        return dataAggrCompactMaxSegmentsDay;
    }

    @Value("${data.aggr.compact.track.points.hour:30}")
    protected int dataAggrCompactTrackPointsHour;
    public int getDataAggrCompactTrackPointsHour() {
        return dataAggrCompactTrackPointsHour;
    }

    @Value("${data.aggr.compact.track.points.day:100}")
    protected int dataAggrCompactTrackPointsDay;
    public int getDataAggrCompactTrackPointsDay() {
        return dataAggrCompactTrackPointsDay;
    }

    @Value("${data.aggr.compact.still.radius.m:50}")
    protected int dataAggrCompactStillRadiusM;
    public int getDataAggrCompactStillRadiusM() {
        return dataAggrCompactStillRadiusM;
    }

    @Value("${data.aggr.file.enabled:true}")
    protected boolean dataAggrFileEnabled;
    public boolean isDataAggrFileEnabled() {
        return dataAggrFileEnabled;
    }

    @Value("${data.aggr.file.root:/data/}")
    protected String dataAggrFileRoot;
    public String getDataAggrFileRoot() {
        return dataAggrFileRoot;
    }

    @Value("${data.aggr.file.retention.hour.years:10}")
    protected int dataAggrFileRetentionHourYears;
    public int getDataAggrFileRetentionHourYears() {
        return dataAggrFileRetentionHourYears;
    }

    @Value("${data.aggr.file.retention.day.years:10}")
    protected int dataAggrFileRetentionDayYears;
    public int getDataAggrFileRetentionDayYears() {
        return dataAggrFileRetentionDayYears;
    }

    @Value("${data.aggr.file.export.delay.days:2}")
    protected int dataAggrFileExportDelayDays;
    public int getDataAggrFileExportDelayDays() {
        return dataAggrFileExportDelayDays;
    }

    @Value("${data.aggr.distinct.max.values:10000}")
    protected int dataAggrDistinctMaxValues;
    public int getDataAggrDistinctMaxValues() {
        return dataAggrDistinctMaxValues;
    }

    @Value("${data.aggr.recalc.max.days:31}")
    protected int dataAggrRecalcMaxDays;
    public int getDataAggrRecalcMaxDays() {
        return dataAggrRecalcMaxDays;
    }

    @Value("${data.aggr.initial.days.back:0}")
    protected int dataAggrInitialDaysBack;
    public int getDataAggrInitialDaysBack() {
        return dataAggrInitialDaysBack;
    }

    @Value("${data.aggr.late.tolerance.minutes:60}")
    protected int dataAggrLateToleranceMinutes;
    public int getDataAggrLateToleranceMinutes() {
        return dataAggrLateToleranceMinutes;
    }

    @Value("${data.aggr.retry.minutes:15}")
    protected int dataAggrRetryMinutes;
    public int getDataAggrRetryMinutes() {
        return dataAggrRetryMinutes;
    }

    @Value("${data.aggr.lock.lease.s:300}")
    protected int dataAggrLockLeaseS;
    public int getDataAggrLockLeaseS() {
        return dataAggrLockLeaseS;
    }

    @Value("${data.aggr.history.days:30}")
    protected int dataAggrHistoryDays;
    public int getDataAggrHistoryDays() {
        return dataAggrHistoryDays;
    }

    @Value("${data.aggr.audit.success:true}")
    protected boolean dataAggrAuditSuccess;
    public boolean isDataAggrAuditSuccess() {
        return dataAggrAuditSuccess;
    }

    @Value("${data.aggr.hour.bucket.span.hours:168}")
    protected int dataAggrHourBucketSpanHours;
    public int getDataAggrHourBucketSpanHours() {
        return dataAggrHourBucketSpanHours;
    }

    @Value("${data.aggr.day.bucket.span.hours:8760}")
    protected int dataAggrDayBucketSpanHours;
    public int getDataAggrDayBucketSpanHours() {
        return dataAggrDayBucketSpanHours;
    }

}
