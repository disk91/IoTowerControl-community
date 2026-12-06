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

import com.disk91.devices.interfaces.DeviceFamilyUnitCategory;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;

@Tag(name = "Device family unit category", description = "A category of units and the units it contains")
public class DeviceFamilyUnitCategoryResponseItf {

    @Schema(
            description = "Category identifier, usable as the 'category' filter of the units API",
            example = "temperature",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceFamilyUnitCategory category;

    @Schema(
            description = "i18n key of the category name",
            example = "dev-unit-cat-temperature",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String slug;

    @ArraySchema(
            arraySchema = @Schema(description = "Units of the category, in display order", requiredMode = Schema.RequiredMode.REQUIRED),
            schema = @Schema(implementation = DeviceFamilyUnitResponseItf.class)
    )
    protected ArrayList<DeviceFamilyUnitResponseItf> units;

    // ==========================
    // Getters & Setters

    public DeviceFamilyUnitCategory getCategory() {
        return category;
    }

    public void setCategory(DeviceFamilyUnitCategory category) {
        this.category = category;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public ArrayList<DeviceFamilyUnitResponseItf> getUnits() {
        return units;
    }

    public void setUnits(ArrayList<DeviceFamilyUnitResponseItf> units) {
        this.units = units;
    }
}
