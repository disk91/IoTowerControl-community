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
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DevFamilyHierarchy;
import com.disk91.devices.interfaces.DeviceBatType;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;

@Tag(name = "Device family update body", description = "Body used to update a device family, every null field is left unchanged. " +
        "Lists (sharedWith, dataStruct, tags, attributes) and objects (decoder, hierarchy) fully replace the existing value when provided.")
public class DeviceFamilyUpdateBody {

    @Schema(
            description = "New scope: 'personal', 'shared' (requires group admin role), 'public' (requires god admin role). Null to keep.",
            example = "shared",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceFamilyScope scope;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "New list of group shortIds the family is shared with ('shared' scope only). Null to keep.",
                    example = "[\"aBcD12\"]",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED
            )
    )
    protected ArrayList<String> sharedWith;

    @Schema(
            description = "New device family name. Null to keep.",
            example = "Milesight EM300-TH",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String name;

    @Schema(
            description = "New description, empty string to clear. Null to keep.",
            example = "Temperature and humidity sensor",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String description;

    @Schema(
            description = "New icon name, empty string to clear. Null to keep.",
            example = "thermometer",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String icon;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "New data structure, replaces the full list. Null to keep.",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED
            ),
            schema = @Schema(implementation = DevFamilyField.class)
    )
    protected ArrayList<DevFamilyField> dataStruct;

    @Schema(
            description = "New decoder configuration. Null to keep.",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DevFamilyDecoder decoder;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "New tag list, replaces the full list. Null to keep.",
                    example = "[\"indoor\", \"lorawan\"]",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED
            )
    )
    protected ArrayList<String> tags;

    @Schema(
            description = "New classification, replaces the full hierarchy. Null to keep.",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DevFamilyHierarchy hierarchy;

    @Schema(
            description = "Device default: type of battery used by the devices, copied into the devices when the family is assigned. MAINS_POWERED when the devices have no battery (capacity and low level forced to 0)." + " Null to keep.",
            example = "LITHIUM_ION_3V6",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceBatType batteryType;

    @Schema(
            description = "Device default: battery capacity in mAh, 0 when unknown (0 to 10000000)." + " Null to keep.",
            example = "2600",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer batteryCapacity;

    @Schema(
            description = "Device default: battery low level in mV, 0 to apply a default based on the battery type (0 to 100000)." + " Null to keep.",
            example = "3300",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer batteryLowLevel;

    @Schema(
            description = "Device default: the device location is updated dynamically from the received positions. The front-end " +
                    "sets it when the data structure has a position device characteristic." + " Null to keep.",
            example = "true",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Boolean dynamicLocation;

    @Schema(
            description = "Device default: the device data are encrypted." + " Null to keep.",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Boolean dataEncrypted;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "Device default: attributes added to every device of the family, optional. Each type and " +
                            "each key in a type is unique." + " Replaces the full list when provided, null to keep.",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED
            )
    )
    protected ArrayList<DevAttribute> attributes;

    @Schema(
            description = "Device default: timezone of the devices, IANA id (Europe/Paris, America/New_York, UTC). Used to " +
                    "compute the aggregation time of the data (local time of the device written as a UTC time)." + " Null to keep.",
            example = "Europe/Paris",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String timezone;


    // ==========================
    // Getters & Setters

    public DeviceFamilyScope getScope() {
        return scope;
    }

    public void setScope(DeviceFamilyScope scope) {
        this.scope = scope;
    }

    public ArrayList<String> getSharedWith() {
        return sharedWith;
    }

    public void setSharedWith(ArrayList<String> sharedWith) {
        this.sharedWith = sharedWith;
    }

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

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public ArrayList<DevFamilyField> getDataStruct() {
        return dataStruct;
    }

    public void setDataStruct(ArrayList<DevFamilyField> dataStruct) {
        this.dataStruct = dataStruct;
    }

    public DevFamilyDecoder getDecoder() {
        return decoder;
    }

    public void setDecoder(DevFamilyDecoder decoder) {
        this.decoder = decoder;
    }

    public ArrayList<String> getTags() {
        return tags;
    }

    public void setTags(ArrayList<String> tags) {
        this.tags = tags;
    }

    public DevFamilyHierarchy getHierarchy() {
        return hierarchy;
    }

    public void setHierarchy(DevFamilyHierarchy hierarchy) {
        this.hierarchy = hierarchy;
    }

    public DeviceBatType getBatteryType() {
        return batteryType;
    }

    public void setBatteryType(DeviceBatType batteryType) {
        this.batteryType = batteryType;
    }

    public Integer getBatteryCapacity() {
        return batteryCapacity;
    }

    public void setBatteryCapacity(Integer batteryCapacity) {
        this.batteryCapacity = batteryCapacity;
    }

    public Integer getBatteryLowLevel() {
        return batteryLowLevel;
    }

    public void setBatteryLowLevel(Integer batteryLowLevel) {
        this.batteryLowLevel = batteryLowLevel;
    }

    public Boolean getDynamicLocation() {
        return dynamicLocation;
    }

    public void setDynamicLocation(Boolean dynamicLocation) {
        this.dynamicLocation = dynamicLocation;
    }

    public Boolean getDataEncrypted() {
        return dataEncrypted;
    }

    public void setDataEncrypted(Boolean dataEncrypted) {
        this.dataEncrypted = dataEncrypted;
    }

    public ArrayList<DevAttribute> getAttributes() {
        return attributes;
    }

    public void setAttributes(ArrayList<DevAttribute> attributes) {
        this.attributes = attributes;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }
}
