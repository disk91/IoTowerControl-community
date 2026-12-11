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

import com.disk91.data.interfaces.DataResolution;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;

@Tag(name = "Device data values", description = "Values of fields of a device over a period")
public class DataDeviceValuesResponseItf {

    @Schema(
            description = "Device id",
            example = "6b1af08b87c5ad6b63dcaff4",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String deviceId;

    @Schema(
            description = "Start of the period, included (ms since epoch)",
            example = "1796818010000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long fromMs;

    @Schema(
            description = "End of the period, included (ms since epoch)",
            example = "1796904410000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long toMs;

    @Schema(
            description = "Resolution chosen from the length of the period: raw (non aggregated data, up to 72h by " +
                    "default), hour or day (aggregated data, not yet available: no value is returned)",
            example = "raw",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DataResolution resolution;

    @Schema(
            description = "False when the resolution is not yet available, the values are then empty",
            example = "true",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean available;

    @Schema(
            description = "True when the number of values has been limited: only the oldest values of the period are " +
                    "returned (HTTP 206), ask for a shorter period or less fields",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean truncated;

    @Schema(
            description = "True when the values are grouped by timestamp in rows",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean grouped;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "Requested fields, in the order of the device family data structure, with their values when not grouped",
                    requiredMode = Schema.RequiredMode.REQUIRED
            ),
            schema = @Schema(implementation = DataFieldResponseItf.class)
    )
    protected List<DataFieldResponseItf> fields = new ArrayList<>();

    @ArraySchema(
            arraySchema = @Schema(
                    description = "Values grouped by timestamp, oldest first. Only when grouped, empty otherwise",
                    requiredMode = Schema.RequiredMode.REQUIRED
            ),
            schema = @Schema(implementation = DataRowResponseItf.class)
    )
    protected List<DataRowResponseItf> rows = new ArrayList<>();

    // ==========================
    // Getters & Setters

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public long getFromMs() {
        return fromMs;
    }

    public void setFromMs(long fromMs) {
        this.fromMs = fromMs;
    }

    public long getToMs() {
        return toMs;
    }

    public void setToMs(long toMs) {
        this.toMs = toMs;
    }

    public DataResolution getResolution() {
        return resolution;
    }

    public void setResolution(DataResolution resolution) {
        this.resolution = resolution;
    }

    public boolean isAvailable() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public void setTruncated(boolean truncated) {
        this.truncated = truncated;
    }

    public boolean isGrouped() {
        return grouped;
    }

    public void setGrouped(boolean grouped) {
        this.grouped = grouped;
    }

    public List<DataFieldResponseItf> getFields() {
        return fields;
    }

    public void setFields(List<DataFieldResponseItf> fields) {
        this.fields = fields;
    }

    public List<DataRowResponseItf> getRows() {
        return rows;
    }

    public void setRows(List<DataRowResponseItf> rows) {
        this.rows = rows;
    }
}
