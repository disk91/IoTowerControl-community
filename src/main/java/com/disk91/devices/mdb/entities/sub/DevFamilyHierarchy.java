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
package com.disk91.devices.mdb.entities.sub;

import com.disk91.common.tools.CloneableObject;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;

@Tag(name = "Device family hierarchy", description = "Classification of a device family: vendor / type / model / version. " +
        "Values are free-form, normalized to lower case.")
public class DevFamilyHierarchy implements CloneableObject<DevFamilyHierarchy> {

    @Schema(
            description = "Vendor name, free-form (lower case)",
            example = "milesight",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String vendor;

    @ArraySchema(
            arraySchema = @Schema(
                description = "Types of sensor, free-form (lower case)",
                example = "[\"temperature\", \"humidity\"]",
                requiredMode = Schema.RequiredMode.NOT_REQUIRED
            )
    )
    protected ArrayList<String> type;

    @Schema(
            description = "Vendor reference of the device model, free-form (lower case)",
            example = "em300-th",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String model;

    @Schema(
            description = "Version of the device, free-form (lower case)",
            example = "v2",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String version;

    // === CLONE ===

    /**
     * Clone - produce a deep copy of this hierarchy
     * @return a new DevFamilyHierarchy instance
     */
    public DevFamilyHierarchy clone() {
        DevFamilyHierarchy h = new DevFamilyHierarchy();
        h.setVendor(vendor);
        h.setType( (type != null) ? new ArrayList<>(type) : new ArrayList<>() );
        h.setModel(model);
        h.setVersion(version);
        return h;
    }

    // === GETTER / SETTER ===

    public String getVendor() {
        return vendor;
    }

    public void setVendor(String vendor) {
        this.vendor = vendor;
    }

    public ArrayList<String> getType() {
        return type;
    }

    public void setType(ArrayList<String> type) {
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
}
