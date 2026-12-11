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

import com.disk91.devices.interfaces.DeviceBatType;
import com.disk91.devices.interfaces.DeviceRole;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.sub.DevLocation;
import com.disk91.devices.interfaces.DeviceState;
import java.util.List;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;

@Tag(name = "Device list element", description = "Summary of a device in a list, master device displayed instead of its instances")
public class DeviceListElementResponseItf {

    @Schema(
            description = "Device id",
            example = "6650f1c2a1b2c3d4e5f60718",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String id;

    @Schema(
            description = "Device name",
            example = "Meeting room sensor",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String name;

    @Schema(
            description = "Device description",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String description;

    @Schema(
            description = "Device icon",
            example = "thermometer",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String icon;

    @Schema(
            description = "Device family id",
            example = "6650f1c2a1b2c3d4e5f60718",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String familyId;

    @Schema(
            description = "Device family name, empty when the family is not found",
            example = "TH-100",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String familyName;

    @Schema(
            description = "Device lifecycle state",
            example = "OPEN",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceState devState;

    @Schema(
            description = "Device sub-state bitfield (0x01 upgradable, 0x02 upgraded, 0x04 configurable, 0x08 configured, 0x10 network subscription, 0x20 user subscription)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int subState;

    @Schema(
            description = "Date of the last state change (ms since epoch)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long devStateDateMs;

    @Schema(
            description = "Date of the last communication (ms since epoch)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long lastSeenDateMs;

    @Schema(
            description = "Battery type, MAINS_POWERED when the device has no battery (percent always 100, no voltage)",
            example = "LITHIUM_ION_3V6",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceBatType batteryType;

    @Schema(
            description = "Last battery level in mV, 0 when unknown",
            example = "3600",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int batteryLevel;

    @Schema(
            description = "Last battery level in percent, -1 when unknown, always 100 for a MAINS_POWERED device",
            example = "80",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int batteryPercent;

    @Schema(
            description = "Low battery level in mV, 0 when unknown",
            example = "3300",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int batteryLowLevel;

    @Schema(
            description = "Customer identifier",
            example = "CUST-0001",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String customerId;

    @ArraySchema(schema = @Schema(implementation = String.class), arraySchema = @Schema(description = "Device tags", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<String> tags;

    @Schema(
            description = "Device data are encrypted",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean dataEncrypted;

    @Schema(
            description = "Number of devices matching the search collapsed in this entry (the device itself or its instances)",
            example = "1",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int matchingInstances;

    @ArraySchema(schema = @Schema(implementation = DeviceGroupResponseItf.class), arraySchema = @Schema(description = "Associated groups, limited to the groups of the requester", requiredMode = Schema.RequiredMode.REQUIRED))
    protected List<DeviceGroupResponseItf> associatedGroups = new ArrayList<>();

    @ArraySchema(schema = @Schema(implementation = DeviceRole.class), arraySchema = @Schema(description = "Roles of the requester on the device: READ display, WRITE load data, ADMIN technical configuration, CONFIG functional configuration requests", requiredMode = Schema.RequiredMode.REQUIRED))
    protected List<DeviceRole> roles = new ArrayList<>();

    @Schema(
            description = "Firmware version",
            example = "1.2.0",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String firmwareVersion;

    @ArraySchema(schema = @Schema(implementation = DevAttribute.class), arraySchema = @Schema(description = "Communication identifiers (never encrypted)", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DevAttribute> communicationIds = new ArrayList<>();

    @Schema(
            description = "Last location, decrypted; locationMs 0 when the device has no location, null when it can't be decrypted",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DevLocation location;


    // ==========================
    // Getters & Setters

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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

    public String getFamilyId() {
        return familyId;
    }

    public void setFamilyId(String familyId) {
        this.familyId = familyId;
    }

    public String getFamilyName() {
        return familyName;
    }

    public void setFamilyName(String familyName) {
        this.familyName = familyName;
    }

    public DeviceState getDevState() {
        return devState;
    }

    public void setDevState(DeviceState devState) {
        this.devState = devState;
    }

    public int getSubState() {
        return subState;
    }

    public void setSubState(int subState) {
        this.subState = subState;
    }

    public long getDevStateDateMs() {
        return devStateDateMs;
    }

    public void setDevStateDateMs(long devStateDateMs) {
        this.devStateDateMs = devStateDateMs;
    }

    public long getLastSeenDateMs() {
        return lastSeenDateMs;
    }

    public void setLastSeenDateMs(long lastSeenDateMs) {
        this.lastSeenDateMs = lastSeenDateMs;
    }

    public DeviceBatType getBatteryType() {
        return batteryType;
    }

    public void setBatteryType(DeviceBatType batteryType) {
        this.batteryType = batteryType;
    }

    public int getBatteryLevel() {
        return batteryLevel;
    }

    public void setBatteryLevel(int batteryLevel) {
        this.batteryLevel = batteryLevel;
    }

    public int getBatteryPercent() {
        return batteryPercent;
    }

    public void setBatteryPercent(int batteryPercent) {
        this.batteryPercent = batteryPercent;
    }

    public int getBatteryLowLevel() {
        return batteryLowLevel;
    }

    public void setBatteryLowLevel(int batteryLowLevel) {
        this.batteryLowLevel = batteryLowLevel;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags;
    }

    public boolean isDataEncrypted() {
        return dataEncrypted;
    }

    public void setDataEncrypted(boolean dataEncrypted) {
        this.dataEncrypted = dataEncrypted;
    }

    public int getMatchingInstances() {
        return matchingInstances;
    }

    public void setMatchingInstances(int matchingInstances) {
        this.matchingInstances = matchingInstances;
    }

    public List<DeviceGroupResponseItf> getAssociatedGroups() {
        return associatedGroups;
    }

    public void setAssociatedGroups(List<DeviceGroupResponseItf> associatedGroups) {
        this.associatedGroups = associatedGroups;
    }

    public String getFirmwareVersion() {
        return firmwareVersion;
    }

    public void setFirmwareVersion(String firmwareVersion) {
        this.firmwareVersion = firmwareVersion;
    }

    public List<DevAttribute> getCommunicationIds() {
        return communicationIds;
    }

    public void setCommunicationIds(List<DevAttribute> communicationIds) {
        this.communicationIds = communicationIds;
    }

    public DevLocation getLocation() {
        return location;
    }

    public void setLocation(DevLocation location) {
        this.location = location;
    }

    public List<DeviceRole> getRoles() {
        return roles;
    }

    public void setRoles(List<DeviceRole> roles) {
        this.roles = roles;
    }

}
