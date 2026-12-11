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
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DevFamilyHierarchy;
import com.disk91.devices.interfaces.DeviceBatType;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;

@Tag(name = "Device family", description = "Full description of a device family")
public class DeviceFamilyResponseItf {

    @Schema(description = "Device family technical identifier", example = "665f1c2e8b3a4d0012345678",
            requiredMode = Schema.RequiredMode.REQUIRED)
    protected String id;

    @Schema(description = "Structure version", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    protected int version;

    @Schema(description = "Scope of the family", example = "shared", requiredMode = Schema.RequiredMode.REQUIRED)
    protected DeviceFamilyScope scope;

    @ArraySchema(arraySchema = @Schema(description = "Groups the family is shared with ('shared' scope only)",
            example = "[\"aBcD12\"]", requiredMode = Schema.RequiredMode.REQUIRED))
    protected ArrayList<String> sharedWith;

    @Schema(description = "Login of the family owner", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
            requiredMode = Schema.RequiredMode.REQUIRED)
    protected String owner;

    @ArraySchema(arraySchema = @Schema(description = "Groups the family is shared with, with their names ('shared' scope only). "
            + "The owner and god admins get all the groups, other users only the groups they can access",
            requiredMode = Schema.RequiredMode.REQUIRED))
    protected ArrayList<DeviceFamilyGroupResponseItf> sharedGroups = new ArrayList<>();

    @Schema(description = "True when the requester can modify or delete this family (owner or god admin)", example = "true",
            requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean editable;

    @Schema(description = "Device family name", example = "Milesight EM300-TH", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String name;

    @Schema(description = "Device family description", example = "Temperature and humidity sensor",
            requiredMode = Schema.RequiredMode.REQUIRED)
    protected String description;

    @Schema(description = "Icon name", example = "thermometer", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String icon;

    @ArraySchema(arraySchema = @Schema(description = "Flat structure of the data produced by the decoder",
            requiredMode = Schema.RequiredMode.REQUIRED), schema = @Schema(implementation = DevFamilyField.class))
    protected ArrayList<DevFamilyField> dataStruct;

    @Schema(description = "Decoder configuration", requiredMode = Schema.RequiredMode.REQUIRED)
    protected DevFamilyDecoder decoder;

    @ArraySchema(arraySchema = @Schema(description = "Search tags", example = "[\"indoor\"]",
            requiredMode = Schema.RequiredMode.REQUIRED))
    protected ArrayList<String> tags;

    @Schema(description = "Classification vendor / type / model / version", requiredMode = Schema.RequiredMode.REQUIRED)
    protected DevFamilyHierarchy hierarchy;

    @Schema(
            description = "Device default: type of battery used by the devices, copied into the devices when the family is assigned. MAINS_POWERED when the devices have no battery.",
            example = "LITHIUM_ION_3V6",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceBatType batteryType;

    @Schema(
            description = "Device default: battery capacity in mAh, 0 when unknown (0 to 10000000).",
            example = "2600",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int batteryCapacity;

    @Schema(
            description = "Device default: battery low level in mV, 0 to apply a default based on the battery type (0 to 100000).",
            example = "3300",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int batteryLowLevel;

    @Schema(
            description = "Device default: the device location is updated dynamically from the received positions. The front-end " +
                    "sets it when the data structure has a position device characteristic.",
            example = "true",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean dynamicLocation;

    @Schema(
            description = "Device default: the device data are encrypted.",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean dataEncrypted;

    @ArraySchema(
            arraySchema = @Schema(
                    description = "Device default: attributes added to every device of the family, optional. Each type and " +
                            "each key in a type is unique.",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED
            )
    )
    protected ArrayList<DevAttribute> attributes;

    @Schema(
            description = "Device default: timezone of the devices, IANA id (Europe/Paris, America/New_York, UTC). Used to " +
                    "compute the aggregation time of the data (local time of the device written as a UTC time).",
            example = "Europe/Paris",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String timezone;

    @Schema(description = "Creation date in ms since epoch", example = "1733400000000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long creationOnMs;

    @Schema(description = "Last modification date in ms since epoch", example = "1733400000000", requiredMode = Schema.RequiredMode.REQUIRED)
    protected long updateOnMs;

    /**
     * Build the response from the entity
     * @param f - device family
     * @param editable - true when the requester can modify the family
     */
    public void buildFrom(DeviceFamily f, boolean editable) {
        this.id = f.getId();
        this.version = f.getVersion();
        this.scope = f.getScope();
        this.sharedWith = f.getSharedWith();
        this.owner = f.getOwner();
        this.editable = editable;
        this.name = f.getName();
        this.description = f.getDescription();
        this.icon = f.getIcon();
        this.dataStruct = f.getDataStruct();
        this.decoder = f.getDecoder();
        this.tags = f.getTags();
        this.hierarchy = f.getHierarchy();
        this.batteryType = f.getBatteryType();
        this.batteryCapacity = f.getBatteryCapacity();
        this.batteryLowLevel = f.getBatteryLowLevel();
        this.dynamicLocation = f.isDynamicLocation();
        this.dataEncrypted = f.isDataEncrypted();
        this.attributes = f.getAttributes();
        this.timezone = f.getTimezone();
        this.creationOnMs = f.getCreationOnMs();
        this.updateOnMs = f.getUpdateOnMs();
    }

    // ==========================
    // Getters & Setters

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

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

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public boolean isEditable() {
        return editable;
    }

    public void setEditable(boolean editable) {
        this.editable = editable;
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

    public long getCreationOnMs() {
        return creationOnMs;
    }

    public void setCreationOnMs(long creationOnMs) {
        this.creationOnMs = creationOnMs;
    }

    public long getUpdateOnMs() {
        return updateOnMs;
    }

    public void setUpdateOnMs(long updateOnMs) {
        this.updateOnMs = updateOnMs;
    }

    public ArrayList<DeviceFamilyGroupResponseItf> getSharedGroups() {
        return sharedGroups;
    }

    public void setSharedGroups(ArrayList<DeviceFamilyGroupResponseItf> sharedGroups) {
        this.sharedGroups = sharedGroups;
    }

    public DeviceBatType getBatteryType() {
        return batteryType;
    }

    public void setBatteryType(DeviceBatType batteryType) {
        this.batteryType = batteryType;
    }

    public int getBatteryCapacity() {
        return batteryCapacity;
    }

    public void setBatteryCapacity(int batteryCapacity) {
        this.batteryCapacity = batteryCapacity;
    }

    public int getBatteryLowLevel() {
        return batteryLowLevel;
    }

    public void setBatteryLowLevel(int batteryLowLevel) {
        this.batteryLowLevel = batteryLowLevel;
    }

    public boolean isDynamicLocation() {
        return dynamicLocation;
    }

    public void setDynamicLocation(boolean dynamicLocation) {
        this.dynamicLocation = dynamicLocation;
    }

    public boolean isDataEncrypted() {
        return dataEncrypted;
    }

    public void setDataEncrypted(boolean dataEncrypted) {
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
