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
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;

@Tag(name = "Data field", description = "Description of a field of the device family and its values")
public class DataFieldResponseItf {

    public static final String DISPLAY_CHART = "chart";
    public static final String DISPLAY_LIST = "list";

    @Schema(
            description = "Field name (device family data structure)",
            example = "temperature",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String name;

    @Schema(
            description = "Field description",
            example = "Ambient temperature",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String description;

    @Schema(
            description = "Field type",
            example = "double",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceFamilyFieldType type;

    @Schema(
            description = "Field unit",
            example = "celsius",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceFamilyFieldUnit unit;

    @Schema(
            description = "The values are arrays",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean isArray;

    @Schema(
            description = "Suggested display: chart for a numeric non array field (points ready for a time chart), " +
                    "list for boolean, string and array fields (timestamped values for a table / timeline)",
            example = "chart",
            allowableValues = { "chart", "list" },
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String display;

    @Schema(
            description = "Aggregation of the field (device family): gives the meaning of the values of the aggregated " +
                    "resolutions",
            example = "avg_min_max",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceFamilyAggregation aggregation;

    @Schema(
            description = "Resolution of the values of this field: the one of the response, except for a field never " +
                    "aggregated (aggregation none) in an hourly / daily response: raw, its received values",
            example = "hour",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DataResolution resolution;

    @Schema(
            description = "Start of the values of this field when it is later than the start of the requested period " +
                    "(ms since epoch): a field never aggregated returns its received values over the last 72 hours " +
                    "(data.query.raw.max.hours) of the period only, nothing before. Null when the whole period is covered",
            example = "1796645210000",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Long fromMs;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "Values of the field, oldest first. Empty when the query is grouped by timestamp (see rows)",
                    requiredMode = Schema.RequiredMode.REQUIRED
            ),
            schema = @Schema(implementation = DataPointResponseItf.class)
    )
    protected List<DataPointResponseItf> points = new ArrayList<>();

    // ==========================
    // Getters & Setters

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public DeviceFamilyFieldType getType() {
        return type;
    }

    public void setType(DeviceFamilyFieldType type) {
        this.type = type;
    }

    public DeviceFamilyFieldUnit getUnit() {
        return unit;
    }

    public void setUnit(DeviceFamilyFieldUnit unit) {
        this.unit = unit;
    }

    public boolean getIsArray() {
        return isArray;
    }

    public void setIsArray(boolean isArray) {
        this.isArray = isArray;
    }

    public String getDisplay() {
        return display;
    }

    public void setDisplay(String display) {
        this.display = display;
    }

    public List<DataPointResponseItf> getPoints() {
        return points;
    }

    public void setPoints(List<DataPointResponseItf> points) {
        this.points = points;
    }
    public DeviceFamilyAggregation getAggregation() {
        return aggregation;
    }

    public void setAggregation(DeviceFamilyAggregation aggregation) {
        this.aggregation = aggregation;
    }

    public DataResolution getResolution() {
        return resolution;
    }

    public void setResolution(DataResolution resolution) {
        this.resolution = resolution;
    }

    public Long getFromMs() {
        return fromMs;
    }

    public void setFromMs(Long fromMs) {
        this.fromMs = fromMs;
    }

}
