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

import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device family unit", description = "One unit usable in a device family data field, with its i18n keys")
public class DeviceFamilyUnitResponseItf {

    @Schema(
            description = "Unit value, as expected in the 'unit' field of a device family data field",
            example = "%RH",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String value;

    @Schema(
            description = "i18n key of the unit name",
            example = "dev-unit-percent-rh",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String slug;

    @Schema(
            description = "i18n key of the unit detailed description",
            example = "dev-unit-percent-rh-note",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    @JsonProperty("note-detail")
    protected String noteDetail;

    /**
     * Build the response from the enum
     * @param u - the unit
     */
    public void buildFrom(DeviceFamilyFieldUnit u) {
        this.value = u.getValue();
        this.slug = u.getSlug();
        this.noteDetail = u.getNoteDetail();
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
}
