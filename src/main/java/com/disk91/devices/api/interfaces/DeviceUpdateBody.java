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
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.sub.DevHardwareId;
import java.util.List;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device update", description = "Technical configuration change of a device by a device admin. Every null field is left unchanged, lists replace the existing value.")
public class DeviceUpdateBody {

    @ArraySchema(schema = @Schema(implementation = DevHardwareId.class), arraySchema = @Schema(description = "Hardware identifiers (type, id)", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DevHardwareId> hardwareIds;

    @Schema(
            description = "Near field identifier (NFC, QR code...)",
            example = "QR-123456",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String nearFieldId;

    @Schema(
            description = "Customer identifier of the device",
            example = "CUST-0001",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String customerId;

    @Schema(
            description = "Onboarding identifier",
            example = "ONB-0001",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String onboardingId;

    @Schema(
            description = "Device family id, must be accessible to the requester",
            example = "6650f1c2a1b2c3d4e5f60718",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String familyId;

    @Schema(
            description = "Device name",
            example = "Meeting room sensor",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String name;

    @Schema(
            description = "Device description",
            example = "Sensor installed in the meeting room",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String description;

    @Schema(
            description = "Device icon, same catalog as the device families",
            example = "thermometer",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String icon;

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

    @Schema(
            description = "FUOTA protocol identifier (display only in the frontend for now)",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String fuotaProtocolId;

    @Schema(
            description = "Battery type, MAINS_POWERED when the device has no battery (capacity and low level are then ignored, the level is 100%)",
            example = "LITHIUM_ION_3V6",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceBatType batteryType;

    @Schema(
            description = "Battery capacity in mAh, 0 for unknown",
            example = "2600",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer batteryCapacity;

    @Schema(
            description = "Low battery level in mV, 0 for unknown",
            example = "3300",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer batteryLowLevel;

    @Schema(
            description = "Device timezone (IANA name), used for the data aggregation",
            example = "Europe/Paris",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String timezone;

    @Schema(
            description = "Billing group shortId, empty to remove; the requester must be group admin or local group admin of the new group",
            example = "JHSLJKZHDJZLn54561",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String billingGroupId;

    @Schema(
            description = "True when the location comes from the device data",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Boolean dynamicLocation;

    @Schema(
            description = "Static location, refused when the location is dynamic",
            example = "",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected DeviceLocationBody location;

    @Schema(
            description = "Encrypt the device data; the change converts the device structure (location, attributes) but not the data already stored",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Boolean dataEncrypted;

    @ArraySchema(schema = @Schema(implementation = DevAttribute.class), arraySchema = @Schema(description = "Device attributes with clear values; a hidden value returned obfuscated keeps the stored value", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DevAttribute> attributes;

    @ArraySchema(schema = @Schema(implementation = DevAttribute.class), arraySchema = @Schema(description = "Communication identifiers (danger zone), each value must not be used by another device", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DevAttribute> communicationIds;


    // ==========================
    // Getters & Setters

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

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getBillingGroupId() {
        return billingGroupId;
    }

    public void setBillingGroupId(String billingGroupId) {
        this.billingGroupId = billingGroupId;
    }

    public Boolean getDynamicLocation() {
        return dynamicLocation;
    }

    public void setDynamicLocation(Boolean dynamicLocation) {
        this.dynamicLocation = dynamicLocation;
    }

    public DeviceLocationBody getLocation() {
        return location;
    }

    public void setLocation(DeviceLocationBody location) {
        this.location = location;
    }

    public Boolean getDataEncrypted() {
        return dataEncrypted;
    }

    public void setDataEncrypted(Boolean dataEncrypted) {
        this.dataEncrypted = dataEncrypted;
    }

    public List<DevAttribute> getAttributes() {
        return attributes;
    }

    public void setAttributes(List<DevAttribute> attributes) {
        this.attributes = attributes;
    }

    public List<DevAttribute> getCommunicationIds() {
        return communicationIds;
    }

    public void setCommunicationIds(List<DevAttribute> communicationIds) {
        this.communicationIds = communicationIds;
    }

}
