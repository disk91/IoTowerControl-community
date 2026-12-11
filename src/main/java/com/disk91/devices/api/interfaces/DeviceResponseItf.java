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
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.sub.DevHardwareId;
import com.disk91.devices.mdb.entities.sub.DevLocation;
import java.util.List;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;

@Tag(name = "Device detail", description = "Device information; the device key, the billing periods and the metadata verification date are never returned, encrypted data are returned decrypted")
public class DeviceResponseItf {

    @Schema(
            description = "Device id",
            example = "6650f1c2a1b2c3d4e5f60718",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String id;

    @Schema(
            description = "Master device id when this device is an instance of a physical device",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String instanceOfId;

    @Schema(
            description = "Public id, empty when not generated",
            example = "a1b2c3d4e5f60718",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String publicId;

    @ArraySchema(schema = @Schema(implementation = DevHardwareId.class), arraySchema = @Schema(description = "Hardware identifiers", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DevHardwareId> hardwareIds = new ArrayList<>();

    @Schema(
            description = "Near field identifier",
            example = "QR-123456",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String nearFieldId;

    @Schema(
            description = "Customer identifier",
            example = "CUST-0001",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String customerId;

    @Schema(
            description = "Data stream id, not modifiable",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String dataStreamId;

    @Schema(
            description = "Onboarding identifier",
            example = "ONB-0001",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String onboardingId;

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
            description = "Device lifecycle state",
            example = "OPEN",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceState devState;

    @Schema(
            description = "Device sub-state bitfield",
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
            description = "Date of the last restart (ms since epoch)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long lastRestartDateMs;

    @Schema(
            description = "Firmware version",
            example = "1.2.3",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String firmwareVersion;

    @Schema(
            description = "Hardware version",
            example = "rev-B",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String hardwareVersion;

    @ArraySchema(schema = @Schema(implementation = String.class), arraySchema = @Schema(description = "Device tags, not modifiable", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<String> tags = new ArrayList<>();

    @Schema(
            description = "FUOTA protocol identifier",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String fuotaProtocolId;

    @Schema(
            description = "Battery type, MAINS_POWERED when the device has no battery (capacity and low level 0, level 0 mV, percent 100)",
            example = "LITHIUM_ION_3V6",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceBatType batteryType;

    @Schema(
            description = "Battery capacity in mAh, 0 when unknown",
            example = "2600",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int batteryCapacity;

    @Schema(
            description = "Low battery level in mV, 0 when unknown",
            example = "3300",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int batteryLowLevel;

    @Schema(
            description = "Last battery level in mV, 0 when unknown",
            example = "3600",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int batteryLevel;

    @Schema(
            description = "Last battery level in percent, -1 when unknown, always 100 for a MAINS_POWERED device",
            example = "80",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int batteryPercent;

    @Schema(
            description = "Date of the last battery update (ms since epoch)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long batteryUpdateMs;

    @Schema(
            description = "Device timezone",
            example = "Europe/Paris",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String timezone;

    @Schema(
            description = "Creator login",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String creationBy;

    @Schema(
            description = "Creation date (ms since epoch)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long creationOnMs;

    @Schema(
            description = "Last modifier login",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String updatedBy;

    @Schema(
            description = "Last modification date (ms since epoch)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long updatedOnMs;

    @Schema(
            description = "Billing group shortId, empty when none or not visible to the requester",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String billingGroupId;

    @Schema(
            description = "Billing group name, empty when none or not visible to the requester",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String billingGroupName;

    @Schema(
            description = "True when the location comes from the device data",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean dynamicLocation;

    @Schema(
            description = "Last location, decrypted",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DevLocation location;

    @Schema(
            description = "Device data are encrypted",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean dataEncrypted;

    @ArraySchema(schema = @Schema(implementation = DevAttribute.class), arraySchema = @Schema(description = "Communication identifiers", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DevAttribute> communicationIds = new ArrayList<>();

    @ArraySchema(schema = @Schema(implementation = DevAttribute.class), arraySchema = @Schema(description = "Attributes with decrypted values; hide_ / chide_ values obfuscated without the WRITE role", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DevAttribute> attributes = new ArrayList<>();

    @ArraySchema(schema = @Schema(implementation = DeviceGroupResponseItf.class), arraySchema = @Schema(description = "Associated groups, limited to the groups of the requester", requiredMode = Schema.RequiredMode.REQUIRED))
    protected List<DeviceGroupResponseItf> associatedGroups = new ArrayList<>();

    @ArraySchema(schema = @Schema(implementation = DeviceRole.class), arraySchema = @Schema(description = "Roles of the requester on the device", requiredMode = Schema.RequiredMode.REQUIRED))
    protected List<DeviceRole> roles = new ArrayList<>();


    // ==========================
    // Getters & Setters

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getInstanceOfId() {
        return instanceOfId;
    }

    public void setInstanceOfId(String instanceOfId) {
        this.instanceOfId = instanceOfId;
    }

    public String getPublicId() {
        return publicId;
    }

    public void setPublicId(String publicId) {
        this.publicId = publicId;
    }

    public List<DevHardwareId> getHardwareIds() {
        return hardwareIds;
    }

    public void setHardwareIds(List<DevHardwareId> hardwareIds) {
        this.hardwareIds = hardwareIds;
    }

    public String getNearFieldId() {
        return nearFieldId;
    }

    public void setNearFieldId(String nearFieldId) {
        this.nearFieldId = nearFieldId;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public String getDataStreamId() {
        return dataStreamId;
    }

    public void setDataStreamId(String dataStreamId) {
        this.dataStreamId = dataStreamId;
    }

    public String getOnboardingId() {
        return onboardingId;
    }

    public void setOnboardingId(String onboardingId) {
        this.onboardingId = onboardingId;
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

    public long getLastRestartDateMs() {
        return lastRestartDateMs;
    }

    public void setLastRestartDateMs(long lastRestartDateMs) {
        this.lastRestartDateMs = lastRestartDateMs;
    }

    public String getFirmwareVersion() {
        return firmwareVersion;
    }

    public void setFirmwareVersion(String firmwareVersion) {
        this.firmwareVersion = firmwareVersion;
    }

    public String getHardwareVersion() {
        return hardwareVersion;
    }

    public void setHardwareVersion(String hardwareVersion) {
        this.hardwareVersion = hardwareVersion;
    }

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags;
    }

    public String getFuotaProtocolId() {
        return fuotaProtocolId;
    }

    public void setFuotaProtocolId(String fuotaProtocolId) {
        this.fuotaProtocolId = fuotaProtocolId;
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

    public long getBatteryUpdateMs() {
        return batteryUpdateMs;
    }

    public void setBatteryUpdateMs(long batteryUpdateMs) {
        this.batteryUpdateMs = batteryUpdateMs;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getCreationBy() {
        return creationBy;
    }

    public void setCreationBy(String creationBy) {
        this.creationBy = creationBy;
    }

    public long getCreationOnMs() {
        return creationOnMs;
    }

    public void setCreationOnMs(long creationOnMs) {
        this.creationOnMs = creationOnMs;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public long getUpdatedOnMs() {
        return updatedOnMs;
    }

    public void setUpdatedOnMs(long updatedOnMs) {
        this.updatedOnMs = updatedOnMs;
    }

    public String getBillingGroupId() {
        return billingGroupId;
    }

    public void setBillingGroupId(String billingGroupId) {
        this.billingGroupId = billingGroupId;
    }

    public String getBillingGroupName() {
        return billingGroupName;
    }

    public void setBillingGroupName(String billingGroupName) {
        this.billingGroupName = billingGroupName;
    }

    public boolean isDynamicLocation() {
        return dynamicLocation;
    }

    public void setDynamicLocation(boolean dynamicLocation) {
        this.dynamicLocation = dynamicLocation;
    }

    public DevLocation getLocation() {
        return location;
    }

    public void setLocation(DevLocation location) {
        this.location = location;
    }

    public boolean isDataEncrypted() {
        return dataEncrypted;
    }

    public void setDataEncrypted(boolean dataEncrypted) {
        this.dataEncrypted = dataEncrypted;
    }

    public List<DevAttribute> getCommunicationIds() {
        return communicationIds;
    }

    public void setCommunicationIds(List<DevAttribute> communicationIds) {
        this.communicationIds = communicationIds;
    }

    public List<DevAttribute> getAttributes() {
        return attributes;
    }

    public void setAttributes(List<DevAttribute> attributes) {
        this.attributes = attributes;
    }

    public List<DeviceGroupResponseItf> getAssociatedGroups() {
        return associatedGroups;
    }

    public void setAssociatedGroups(List<DeviceGroupResponseItf> associatedGroups) {
        this.associatedGroups = associatedGroups;
    }

    public List<DeviceRole> getRoles() {
        return roles;
    }

    public void setRoles(List<DeviceRole> roles) {
        this.roles = roles;
    }

}
