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
package com.disk91.devices.api.interfaces;

import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device family aggregation", description = "One aggregation type usable in a device family data field, with its i18n keys")
public class DeviceFamilyAggregationResponseItf {

    @Schema(
            description = "Aggregation value, as expected in the 'aggregation' field of a device family data field",
            example = "avg_min_max",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String value;

    @Schema(
            description = "i18n key of the aggregation name",
            example = "dev-aggr-avg-min-max",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String slug;

    @Schema(
            description = "i18n key of the aggregation detailed description",
            example = "dev-aggr-avg-min-max-note",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    @JsonProperty("note-detail")
    protected String noteDetail;

    @Schema(
            description = "True when the aggregation can only be used on a numeric (integer, double) field",
            example = "true",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean numericOnly;

    @Schema(
            description = "True when the aggregation can be used on an array field",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean arrayCompatible;

    /**
     * Build the response from the enum
     * @param a - the aggregation
     */
    public void buildFrom(DeviceFamilyAggregation a) {
        this.value = a.getValue();
        this.slug = a.getSlug();
        this.noteDetail = a.getNoteDetail();
        this.numericOnly = a.isNumericOnly();
        this.arrayCompatible = a.isArrayCompatible();
    }

    // ==========================
    // Getters & Setters

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    @JsonProperty("note-detail")
    public String getNoteDetail() {
        return noteDetail;
    }

    @JsonProperty("note-detail")
    public void setNoteDetail(String noteDetail) {
        this.noteDetail = noteDetail;
    }

    public boolean isNumericOnly() {
        return numericOnly;
    }

    public void setNumericOnly(boolean numericOnly) {
        this.numericOnly = numericOnly;
    }

    public boolean isArrayCompatible() {
        return arrayCompatible;
    }

    public void setArrayCompatible(boolean arrayCompatible) {
        this.arrayCompatible = arrayCompatible;
    }
}
