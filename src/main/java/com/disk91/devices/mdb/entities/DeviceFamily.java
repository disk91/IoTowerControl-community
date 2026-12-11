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
package com.disk91.devices.mdb.entities;

import com.disk91.common.tools.CloneableObject;
import com.disk91.devices.interfaces.DeviceBatType;
import com.disk91.devices.interfaces.DeviceFamilyScope;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DevFamilyHierarchy;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.Collection;

/**
 * DeviceFamily - Information common to a family of devices: the structure of the data produced by the devices,
 * the way the data is decoded and a classification (vendor / type / model / version + tags) used for search.
 * A device family is personal (owner only), shared with groups, or public. Only the owner (or a god admin)
 * can modify it.
 */
@Document(collection = "devices_families")
@CompoundIndexes({
        @CompoundIndex(name = "scope_owner_idx", def = "{'scope': 1, 'owner': 1}"),
        @CompoundIndex(name = "shared_with_idx", def = "{'sharedWith': 1}"),
        @CompoundIndex(name = "hierarchy_idx", def = "{'hierarchy.vendor': 1, 'hierarchy.type': 1, 'hierarchy.model': 1, 'hierarchy.version': 1}"),
        @CompoundIndex(name = "tags_idx", def = "{'tags': 1}")
})
public class DeviceFamily implements CloneableObject<DeviceFamily> {

    @Transient
    public static final int DEVICE_FAMILY_VERSION = 1;

    @Id
    protected String id;

    // Structure version for future migrations
    protected int version;

    // Optimistic locking revision, protects against concurrent updates
    @Version
    protected Long revision;

    // Visibility scope of the family
    protected DeviceFamilyScope scope;

    // Groups the family is shared with (SHARED scope only)
    protected ArrayList<String> sharedWith;

    // Login of the user who created the family, only this user (or a god admin) can modify it
    protected String owner;

    // Device family name
    protected String name;

    // Free text description
    protected String description;

    // Icon name used by the front-end
    protected String icon;

    // Flat structure of the data produced by the decoder
    protected ArrayList<DevFamilyField> dataStruct;

    // Decoder configuration
    protected DevFamilyDecoder decoder;

    // Search tags (lower case)
    protected ArrayList<String> tags;

    // Classification vendor / type / model / version (lower case)
    protected DevFamilyHierarchy hierarchy;

    // Device defaults: copied into the devices when the family is assigned
    // type of battery used by the devices
    protected DeviceBatType batteryType;
    // battery capacity in mAh, 0 when unknown
    protected int batteryCapacity;
    // battery low level in mV, 0 when a default based on the type applies
    protected int batteryLowLevel;
    // the device location is updated dynamically from the received positions
    protected boolean dynamicLocation;
    // the device data are encrypted
    protected boolean dataEncrypted;
    // attributes added to every device of the family (optional)
    protected ArrayList<DevAttribute> attributes;
    // timezone of the devices (IANA id like Europe/Paris), used to compute the aggregation time of the data
    protected String timezone;

    // Creation and last modification tracking
    protected long creationOnMs;
    protected String creationBy;
    protected long updateOnMs;
    protected String updateBy;

    // ========================================

    /**
     * Factory - Build an empty DeviceFamily ready to be filled and persisted
     * @param owner - login of the owner
     * @param scope - visibility scope
     * @param now - creation time in ms
     * @return initialized DeviceFamily with empty lists
     */
    public static DeviceFamily newDeviceFamily(String owner, DeviceFamilyScope scope, long now) {
        DeviceFamily f = new DeviceFamily();
        f.setVersion(DEVICE_FAMILY_VERSION);
        f.setOwner(owner);
        f.setScope(scope);
        f.setSharedWith(new ArrayList<>());
        f.setName("");
        f.setDescription("");
        f.setIcon("");
        f.setDataStruct(new ArrayList<>());
        f.setDecoder(null);
        f.setTags(new ArrayList<>());
        f.setHierarchy(new DevFamilyHierarchy());
        f.setBatteryType(DeviceBatType.UNKNOWN_BATTERY_TYPE);
        f.setBatteryCapacity(0);
        f.setBatteryLowLevel(0);
        f.setDynamicLocation(false);
        f.setDataEncrypted(false);
        f.setAttributes(new ArrayList<>());
        f.setTimezone(Device.DEFAULT_TIMEZONE);
        f.setCreationOnMs(now);
        f.setCreationBy(owner);
        f.setUpdateOnMs(now);
        f.setUpdateBy(owner);
        return f;
    }

    // ========================================

    /**
     * Get the fields of the data structure marked as device characteristic (battery, position)
     * @return the device characteristic fields, empty list when the family has none
     */
    @JsonIgnore
    public List<DevFamilyField> getDeviceCharacteristicFields() {
        if ( dataStruct == null ) return List.of();
        return dataStruct.stream().filter(f -> f != null && f.getIsDeviceCharacteristic()).toList();
    }

    /**
     * Return true when the given login is the owner of this family
     * @param login - user login
     * @return true when owner
     */
    public boolean isOwner(String login) {
        return this.owner != null && login != null && this.owner.compareTo(login) == 0;
    }

    /**
     * Return true when one of the given groups gives access to this shared family
     * @param groups - all the groups accessible to the user, sub-groups included (see UserGroupRolesService)
     * @return true when one group matches
     */
    public boolean isSharedWithOneOf(Collection<String> groups) {
        if ( this.scope != DeviceFamilyScope.SHARED || this.sharedWith == null || groups == null ) return false;
        for ( String g : this.sharedWith ) {
            if ( groups.contains(g) ) return true;
        }
        return false;
    }

    // ========================================

    /**
     * Clone - produce a deep copy of this DeviceFamily
     * @return a new DeviceFamily instance with all fields copied
     */
    public DeviceFamily clone() {
        DeviceFamily f = new DeviceFamily();
        f.setId(id);
        f.setVersion(version);
        f.setRevision(revision);
        f.setScope(scope);
        f.setSharedWith( (sharedWith != null) ? new ArrayList<>(sharedWith) : new ArrayList<>() );
        f.setOwner(owner);
        f.setName(name);
        f.setDescription(description);
        f.setIcon(icon);
        f.setDataStruct(new ArrayList<>());
        if ( dataStruct != null ) {
            for ( DevFamilyField d : dataStruct ) {
                f.getDataStruct().add(d.clone());
            }
        }
        f.setDecoder( (decoder != null) ? decoder.clone() : null );
        f.setTags( (tags != null) ? new ArrayList<>(tags) : new ArrayList<>() );
        f.setHierarchy( (hierarchy != null) ? hierarchy.clone() : new DevFamilyHierarchy() );
        f.setBatteryType(batteryType);
        f.setBatteryCapacity(batteryCapacity);
        f.setBatteryLowLevel(batteryLowLevel);
        f.setDynamicLocation(dynamicLocation);
        f.setDataEncrypted(dataEncrypted);
        f.setAttributes(new ArrayList<>());
        if ( attributes != null ) {
            for ( DevAttribute a : attributes ) {
                f.getAttributes().add(a.clone());
            }
        }
        f.setTimezone(timezone);
        f.setCreationOnMs(creationOnMs);
        f.setCreationBy(creationBy);
        f.setUpdateOnMs(updateOnMs);
        f.setUpdateBy(updateBy);
        return f;
    }

    // ========================================
    // Getter / Setter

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

    public Long getRevision() {
        return revision;
    }

    public void setRevision(Long revision) {
        this.revision = revision;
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

    public String getCreationBy() {
        return creationBy;
    }

    public void setCreationBy(String creationBy) {
        this.creationBy = creationBy;
    }

    public long getUpdateOnMs() {
        return updateOnMs;
    }

    public void setUpdateOnMs(long updateOnMs) {
        this.updateOnMs = updateOnMs;
    }

    public String getUpdateBy() {
        return updateBy;
    }

    public void setUpdateBy(String updateBy) {
        this.updateBy = updateBy;
    }

    /**
     * Apply the battery rules of the device defaults: a mains powered device has no battery capacity and no low level
     */
    public void normalizeBattery() {
        if ( getBatteryType().isMainsPowered() ) {
            batteryCapacity = 0;
            batteryLowLevel = 0;
        }
    }

    public DeviceBatType getBatteryType() {
        // Families created before the device defaults have no battery type
        return ( batteryType != null ) ? batteryType : DeviceBatType.UNKNOWN_BATTERY_TYPE;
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
        // Families created before the device defaults have no attribute list
        if ( attributes == null ) attributes = new ArrayList<>();
        return attributes;
    }

    public void setAttributes(ArrayList<DevAttribute> attributes) {
        this.attributes = attributes;
    }

    public String getTimezone() {
        // Families created before the timezone support are in UTC
        return ( timezone != null && !timezone.isEmpty() ) ? timezone : Device.DEFAULT_TIMEZONE;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }
}
