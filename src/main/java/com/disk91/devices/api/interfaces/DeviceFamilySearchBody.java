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

import com.disk91.devices.interfaces.DeviceFamilyScope;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;

@Tag(name = "Device family search body", description = "Criteria to search the accessible device families, every empty criterion is ignored")
public class DeviceFamilySearchBody {

    @Schema(
            description = "Restrict to a scope: 'personal', 'shared', 'public'",
            example = "public",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceFamilyScope scope;

    @Schema(
            description = "Vendor (exact match, case-insensitive)",
            example = "milesight",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String vendor;

    @Schema(
            description = "Sensor type (exact match on one of the family types, case-insensitive)",
            example = "temperature",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String type;

    @Schema(
            description = "Model (exact match, case-insensitive)",
            example = "em300-th",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String model;

    @Schema(
            description = "Version (exact match, case-insensitive)",
            example = "v2",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String version;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "Tags, all of them must be present on the family (case-insensitive)",
                    example = "[\"indoor\"]",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED
            )
    )
    protected ArrayList<String> tags;

    @Schema(
            description = "Part of the family name (contains, case-insensitive)",
            example = "em300",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String name;

    @Schema(
            description = "Page number, starting at 0",
            example = "0",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int page;

    @Schema(
            description = "Page size, 0 for the default size, limited by the platform maximum",
            example = "50",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int size;


    // ==========================
    // Getters & Setters

    public DeviceFamilyScope getScope() {
        return scope;
    }

    public void setScope(DeviceFamilyScope scope) {
        this.scope = scope;
    }

    public String getVendor() {
        return vendor;
    }

    public void setVendor(String vendor) {
        this.vendor = vendor;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public ArrayList<String> getTags() {
        return tags;
    }

    public void setTags(ArrayList<String> tags) {
        this.tags = tags;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }
}
