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
import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device family data field", description = "One field of the flat data structure produced by the decoder of a device family")
public class DevFamilyField implements CloneableObject<DevFamilyField> {

    @Schema(
            description = "Field name, must match the name of the field in the decoder output, unique in the family",
            example = "temperature",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String name;

    @Schema(
            description = "Free text description of the field",
            example = "Ambient temperature measured by the internal sensor",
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
            description = "True when the field is an array of values of the given type",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean isArray;

    @Schema(
            description = "Field unit, 'none' when not provided",
            example = "celsius",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceFamilyFieldUnit unit;

    @Schema(
            description = "When true, the decoder rejects frames without this field",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean isMandatory;

    @Schema(
            description = "Aggregation applied on this field over a period of time, 'none' when not provided. " +
                    "sum, avg_min_max, min, max, increase, counter require a numeric (integer, double) non-array field.",
            example = "avg_min_max",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceFamilyAggregation aggregation;

    @Schema(
            description = "When true, the field values are stored encrypted with the device key. Chosen when the field " +
                    "is created (with the family or added by an update), it can't be changed later. Not available for the boolean type.",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean encrypted = false;

    @Schema(
            description = "Device characteristic: when true, the last known value of the field is kept in the device. " +
                    "The characteristic is given by the unit: mV / V (battery voltage), percent (battery level), " +
                    "latitude, longitude, altitude, accuracy_meter (device position). Requires a non-array integer or " +
                    "double field, not encrypted. At most one field per characteristic, latitude and longitude go together.",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean isDeviceCharacteristic = false;

    // === CLONE ===

    /**
     * Clone - produce a copy of this field (all members are immutable)
     * @return a new DevFamilyField instance
     */
    public DevFamilyField clone() {
        DevFamilyField f = new DevFamilyField();
        f.setName(name);
        f.setDescription(description);
        f.setType(type);
        f.setIsArray(isArray);
        f.setUnit(unit);
        f.setIsMandatory(isMandatory);
        f.setAggregation(aggregation);
        f.setEncrypted(encrypted);
        f.setIsDeviceCharacteristic(isDeviceCharacteristic);
        return f;
    }

    // === GETTER / SETTER ===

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

    public boolean getIsArray() {
        return isArray;
    }

    public void setIsArray(boolean isArray) {
        this.isArray = isArray;
    }

    public DeviceFamilyFieldUnit getUnit() {
        return unit;
    }

    public void setUnit(DeviceFamilyFieldUnit unit) {
        this.unit = unit;
    }

    public boolean getIsMandatory() {
        return isMandatory;
    }

    public void setIsMandatory(boolean isMandatory) {
        this.isMandatory = isMandatory;
    }

    public DeviceFamilyAggregation getAggregation() {
        return aggregation;
    }

    public void setAggregation(DeviceFamilyAggregation aggregation) {
        this.aggregation = aggregation;
    }

    public boolean getEncrypted() {
        return encrypted;
    }

    public void setEncrypted(boolean encrypted) {
        this.encrypted = encrypted;
    }

    public boolean getIsDeviceCharacteristic() {
        return isDeviceCharacteristic;
    }

    public void setIsDeviceCharacteristic(boolean isDeviceCharacteristic) {
        this.isDeviceCharacteristic = isDeviceCharacteristic;
    }
}
