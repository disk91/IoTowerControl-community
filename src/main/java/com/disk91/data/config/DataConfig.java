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

}
