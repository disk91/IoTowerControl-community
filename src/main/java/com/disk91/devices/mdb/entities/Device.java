/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2024.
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

/**
 * UserPending -  This class stores account creation requests awaiting email validation and handles confirmations.
 * Entries are automatically removed either upon activation or after a specified period.
 */

package com.disk91.devices.mdb.entities;


import com.disk91.common.interfaces.KeyValues;
import com.disk91.common.tools.CloneableObject;
import com.disk91.common.tools.EncryptionHelper;
import com.disk91.common.tools.GeolocationTools;
import com.disk91.common.tools.HexCodingTools;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITTooManyException;
import com.disk91.devices.interfaces.DeviceBatType;
import com.disk91.devices.interfaces.DeviceCharacteristic;
import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.sub.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.uber.h3core.H3Core;
import com.uber.h3core.util.LatLng;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static com.disk91.devices.interfaces.DeviceBatType.UNKNOWN_BATTERY_TYPE;
import static com.disk91.devices.interfaces.DeviceState.IDENTIFIED;

@Document(collection = "devices")
@CompoundIndexes({
        @CompoundIndex(name = "publicId", def = "{'publicId': 'hashed'}"),
        @CompoundIndex(name = "nearFieldId", def = "{'nearFieldId': 'hashed'}"),
        @CompoundIndex(name = "customerId", def = "{'customerId': 'hashed'}"),
        @CompoundIndex(name = "dataStreamId", def = "{'dataStreamId': 'hashed'}"),
        @CompoundIndex(name = "name", def = "{'name': 'hashed'}"),
        @CompoundIndex(name = "comm_type_param_idx", def = "{'communicationIds.type': 1, 'communicationIds.param': 1}")
})
public class Device implements CloneableObject<Device> {

    @Transient
    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Transient
    public static final int DEVICE_VERSION = 1;

    @Id
    protected String id;

    // The device structure version
    protected int version;

    // This represents the ID of a master device to which this device is linked.
    // It is used when a reusable physical device is instantiated as a new, distinct device,
    // while maintaining a reference to the original physical device.
    // Format - MongoID ; refer to the master device ID field
    protected String instanceOfId;

    // This is a random key that can be generated to make this object publicly accessible to anyone who knows
    // this key. For example, to track a package, the user can know this key (tracking number) which allows them to access the
    // data of this specific object.
    protected String publicId;

    // This is an identification associated with the object, hardware-related, and can be used to search for
    // it. It can be a MAC address, a Sigfox ID, or something else. An object can have multiple hardware identifiers.
    protected ArrayList<DevHardwareId> hardwareIds;

    // This is an identification associated with the object that will be easily manipulated by the user,
    // for example, for onboarding, a QR code, an NFC ID, or RFID; it is randomly generated or assigned during the manufacturing process.
    protected String nearFieldId;

    // This is a business-related identification, assigned by the user, for example, an order number or an
    // ID from another system.
    protected String customerId;

    // This identifier links to a data stream, aiming to decouple the data from the physical object. This way,
    // it is possible to clean the data of an object without necessarily deleting it, or to link data even if the object has been
    // replaced. This is useful in case of failure, for example.
    protected String dataStreamId;

    // This identifier is used to associate the object during onboarding. Unlike the near field id, this
    // onboarding ID is considered a secret, a random value that only the person holding the object can know. This secures
    // the ownership of the object. Generally, after use, this code is changed and will be required to reassign ownership to another user.
    protected String onboardingId;

    // This identifier refers to a family of objects, a free field used to identify the type of object and the
    // common behaviors associated with it. It can be a string giving the name of the object or an ID corresponding to a
    // specific entity with its own attributes, usable in other modules.
    protected String familyId;

    // device name, this is the name of the device, given by device owner or manager
    protected String name;

    // device description, this is a free text description of the device, given by device owner or manager
    protected String description;

    // device associated icon for representation in fron-end applications
    protected String icon;

    // Current device state, see the device life cycle management section for more information
    protected DeviceState devState;
    // Current device sub state, these one can be cumulated in a bit field.
    protected DevSubState subState;
    // Current device state date in MS since epoch, this is the date of the last state change
    protected long devStateDateMs;

    // last seen date in MS since epoch, this is the last time the device was seen by the platform
    protected long lastSeenDateMs;
    // last restart date in MS since epoch, this is the last time the device was restarted
    protected long lastRestartDateMs;

    // last metadata verification, this is the last time we verify the network metadata of the device. This is to
    // avoid verification on every message received.
    protected long lastMetadataVerificationMs;

    // firmware version, this is the version of the firmware running on the device
    protected String firmwareVersion;
    // hardware version, this is the version of the hardware running on the device
    protected String hardwareVersion;

    // List of associated tags. Tags are used for device common actions, like firmware update.
    // Allowing to have different behavior / version per tag, like having a Beta group ...
    protected ArrayList<String> tags;

    // Driver Id for the FUOTA, this will decide the device rules for operating the firmware updates
    protected String fuotaProtocolId;

    // type of battery used in the device, this allows some autonomy calculation
    protected DeviceBatType batteryType;
    // capacity of the battery used in the device, this allows some autonomy calculation, in mAh
    protected int batteryCapacity;
    // low level of the battery used in the device, when 0, a default base on type applies, in mV
    protected int batteryLowLevel;
    // level of the battery used in the device, in mV
    protected int batteryLevel;
    // timezone of the device (IANA id like Europe/Paris), copied from the family at creation. Used to compute the
    // aggregation time of the data: the local time of the device written as a UTC time
    protected String timezone;

    // last known battery level in percent, -1 when unknown
    protected int batteryPercent = -1;
    // date of the last battery state update (voltage or level) in MS since epoch, 0 when never updated
    protected long batteryUpdateMs = 0;

    // user login of the creator
    protected String creationBy;
    // date of creation in MS since epoch
    protected long creationOnMs;
    // user login of the updater
    protected String updatedBy;

    // updatedBy value prefix for the automatic updates (network synchronization...), followed by the source name
    public static final String SYSTEM_UPDATER_PREFIX = "system:";
    // date of update in MS since epoch
    protected long updatedOnMs;

    // billing period start date in MS since epoch
    protected long billingPeriodStartMs;
    // billing period end date in MS since epoch
    protected long billingPeriodEndMs;
    // billing group id, this is the id used to identify the billing group. This is a Group
    // where the biling information are attached
    protected String billingGroupId;

    // dynamic location flag, this is the flag used to identify if the device is a dynamic location device
    // when true, the device position can be updated based on network information dynamically.
    protected boolean dynamicLocation;
    // Position of the device
    protected DevLocation location;

    // device data is encrypted flag, this is the flag used to identify if the device data is encrypted
    // The encryption information are stored as part of the attributes. This is mostly used for the pivot
    // messages, the data can be later stored encrypted or not based on the device family definition.
    protected boolean dataEncrypted;

    // device specific data encryption key, never exposed outside the backend (combined with the server key)
    @JsonIgnore
    protected byte[] dataEncryptionKey;

    // list of communication ids, this is the list of communication ids used by the device
    protected ArrayList<DevAttribute> communicationIds;

    // list of attributes to be associated with the device
    protected ArrayList<DevAttribute> attributes;

    // list of groups to be associated with the device
    protected ArrayList<DevGroupAssociated> associatedGroups;

    // ========================================

    public static Device newDevice(String user) {
        Device device = new Device();
        device.setVersion(Device.DEVICE_VERSION);
        device.setInstanceOfId("");
        device.setPublicId("");
        device.setHardwareIds(new ArrayList<>());
        device.setNearFieldId("");
        device.setCustomerId("");
        device.setDataStreamId("");
        device.setOnboardingId("");
        device.setFamilyId("");
        device.setName("");
        device.setDescription("");
        device.setIcon("");
        device.setDevState(IDENTIFIED);
        device.setSubState(DevSubState.initNone());
        device.setDevStateDateMs(Now.NowUtcMs());
        device.setLastSeenDateMs(0);
        device.setLastRestartDateMs(0);
        device.setLastMetadataVerificationMs(0);
        device.setFirmwareVersion("");
        device.setHardwareVersion("");
        device.setFuotaProtocolId("");
        device.setTags(new ArrayList<>());
        device.setBatteryType(UNKNOWN_BATTERY_TYPE);
        device.setBatteryCapacity(0);
        device.setBatteryLowLevel(0);
        device.setBatteryLevel(0);
        device.setBatteryPercent(-1);
        device.setTimezone(DEFAULT_TIMEZONE);
        device.setBatteryUpdateMs(0);
        device.setCreationBy(user);
        device.setCreationOnMs(Now.NowUtcMs());
        device.setUpdatedBy(user);
        device.setUpdatedOnMs(Now.NowUtcMs());
        device.setBillingPeriodStartMs(0);
        device.setBillingPeriodEndMs(0);
        device.setBillingGroupId("");
        device.setDynamicLocation(false);
        DevLocation loc = new DevLocation();
        loc.setLocationMs(0);
        loc.setLatitude(0);
        loc.setLongitude(0);
        loc.setAltitude(0);
        loc.setAccuracy(0);
        loc.setFloor("");
        loc.setReferential("");
        device.setLocation(loc);
        device.setDataEncrypted(false);
        device.createKey();
        device.setCommunicationIds(new ArrayList<>());
        device.setAttributes(new ArrayList<>());
        device.setAssociatedGroups(new ArrayList<>());
        return device;
    }

    // ===========================================================================
    // Data encryption this is applied to device data and
    // not the device structure. What is in the device structure
    // is managed by the device encryption flag and uses the common server key
    // for the encryption.
    // What is related to the data module uses the device key for encryption when
    // the field in the device family is marked as encrypted.

    @Transient
    public static final int DATA_KEY_SIZE = 16;

    // 16 bytes IV for the AES encryption of the device data
    @Transient
    private static final String IV = "7f3a91c45e08b26d13ac5f9e40d72b68";

    /**
     * Initialize the device data encryption key with a random value when not yet set. An existing key is never
     * replaced, the data already encrypted with it would not be readable anymore.
     * @return true when a key has been created, false when the device already had one
     */
    public boolean createKey() {
        if ( this.dataEncryptionKey != null && this.dataEncryptionKey.length == DATA_KEY_SIZE ) return false;
        byte[] key = new byte[DATA_KEY_SIZE];
        new SecureRandom().nextBytes(key);
        this.dataEncryptionKey = key;
        return true;
    }

    /**
     * Return true when the device has a data encryption key
     * @return true when the key is set
     */
    @JsonIgnore
    public boolean hasDataEncryptionKey() {
        return ( this.dataEncryptionKey != null && this.dataEncryptionKey.length == DATA_KEY_SIZE );
    }

    /**
     * Compose the encryption key: server key (configuration) xor device key, both 16 bytes
     * @param serverKey - server key from the configuration file (devices.data.encryption.key), 32 hex characters
     * @return the 16 bytes AES key as an hex string
     * @throws ITParseException - when one of the keys is missing or has a wrong size
     */
    protected String getDataKey(String serverKey) throws ITParseException {
        if ( !hasDataEncryptionKey() ) throw new ITParseException("dev-encryption-key-not-set");
        if ( serverKey == null || serverKey.length() != DATA_KEY_SIZE * 2 ) throw new ITParseException("dev-encryption-srvkey-invalid");
        byte[] _serverKey = HexCodingTools.getByteArrayFromHexString(serverKey);
        if ( _serverKey.length != DATA_KEY_SIZE ) throw new ITParseException("dev-encryption-srvkey-invalid");
        byte[] key = new byte[DATA_KEY_SIZE];
        for ( int i = 0 ; i < DATA_KEY_SIZE ; i++ ) {
            key[i] = (byte) (_serverKey[i] ^ this.dataEncryptionKey[i]);
        }
        return HexCodingTools.bytesToHex(key);
    }

    /**
     * Encrypt a String with the device key. Leading / trailing spaces and trailing null characters are not
     * preserved by the decryption.
     * @param value - clear text value
     * @param serverKey - server key from the configuration file
     * @return the encrypted value, base64 encoded
     * @throws ITParseException - when the value or a key is missing, or the encryption fails
     */
    public String encrypt(String value, String serverKey) throws ITParseException {
        if ( value == null ) throw new ITParseException("dev-encryption-null-value");
        String r = EncryptionHelper.encrypt(value, IV, getDataKey(serverKey));
        if ( r == null ) throw new ITParseException("dev-encryption-failed");
        return r;
    }

    /**
     * Encrypt an integer with the device key
     * @param value - clear value
     * @param serverKey - server key from the configuration file
     * @return the encrypted value, base64 encoded
     * @throws ITParseException - when a key is missing or the encryption fails
     */
    public String encrypt(int value, String serverKey) throws ITParseException {
        return encrypt(Integer.toString(value), serverKey);
    }

    /**
     * Encrypt a double with the device key, the decrypted value is exactly the same (NaN / Infinity included)
     * @param value - clear value
     * @param serverKey - server key from the configuration file
     * @return the encrypted value, base64 encoded
     * @throws ITParseException - when a key is missing or the encryption fails
     */
    public String encrypt(double value, String serverKey) throws ITParseException {
        return encrypt(Double.toString(value), serverKey);
    }

    /**
     * Decrypt a String encrypted with the device key
     * @param encrypted - encrypted value, base64 encoded
     * @param serverKey - server key from the configuration file
     * @return the clear text value
     * @throws ITParseException - when the value or a key is missing, or the decryption fails
     */
    public String decryptString(String encrypted, String serverKey) throws ITParseException {
        if ( encrypted == null ) throw new ITParseException("dev-encryption-null-value");
        String r;
        try {
            r = EncryptionHelper.decrypt(encrypted, IV, getDataKey(serverKey));
        } catch (IllegalArgumentException x) {
            // not a base64 value
            throw new ITParseException("dev-decryption-failed");
        }
        if ( r == null ) throw new ITParseException("dev-decryption-failed");
        return r;
    }

    /**
     * Decrypt an integer encrypted with the device key
     * @param encrypted - encrypted value, base64 encoded
     * @param serverKey - server key from the configuration file
     * @return the clear value
     * @throws ITParseException - when a key is missing, the decryption fails or the value is not an integer
     */
    public int decryptInt(String encrypted, String serverKey) throws ITParseException {
        try {
            return Integer.parseInt(decryptString(encrypted, serverKey));
        } catch (NumberFormatException x) {
            throw new ITParseException("dev-decryption-failed");
        }
    }

    /**
     * Decrypt a double encrypted with the device key
     * @param encrypted - encrypted value, base64 encoded
     * @param serverKey - server key from the configuration file
     * @return the clear value
     * @throws ITParseException - when a key is missing, the decryption fails or the value is not a number
     */
    public double decryptDouble(String encrypted, String serverKey) throws ITParseException {
        try {
            return Double.parseDouble(decryptString(encrypted, serverKey));
        } catch (NumberFormatException x) {
            throw new ITParseException("dev-decryption-failed");
        }
    }

    // ========================================

    public Device clone() {
        Device u = new Device();
        u.setId(id);
        u.setVersion(version);
        u.setInstanceOfId(instanceOfId);
        u.setPublicId(publicId);
        // Devices stored without some lists (older or partial documents) are cloned with empty lists
        u.setHardwareIds(new ArrayList<>());
        if ( hardwareIds != null ) {
            for (DevHardwareId hardwareId : hardwareIds) {
                u.getHardwareIds().add(hardwareId.clone());
            }
        }
        u.setNearFieldId(nearFieldId);
        u.setCustomerId(customerId);
        u.setDataStreamId(dataStreamId);
        u.setOnboardingId(onboardingId);
        u.setFamilyId(familyId);
        u.setName(name);
        u.setDescription(description);
        u.setIcon(icon);
        u.setDevState(devState);
        if ( subState != null ) {
            u.setSubState(subState.clone());
        } else {
            u.setSubState(DevSubState.initNone());
        }
        u.setDevStateDateMs(devStateDateMs);
        u.setLastSeenDateMs(lastSeenDateMs);
        u.setLastRestartDateMs(lastRestartDateMs);
        u.setLastMetadataVerificationMs(lastMetadataVerificationMs);
        u.setFirmwareVersion(firmwareVersion);
        u.setHardwareVersion(hardwareVersion);
        u.setFuotaProtocolId(fuotaProtocolId);
        u.setTags(new ArrayList<>());
        if ( tags != null ) {
            for ( String t : tags ) {
                u.getTags().add(t);
            }
        }
        u.setBatteryType(batteryType);
        u.setBatteryCapacity(batteryCapacity);
        u.setBatteryLowLevel(batteryLowLevel);
        u.setBatteryLevel(batteryLevel);
        u.setBatteryPercent(batteryPercent);
        u.setTimezone(timezone);
        u.setBatteryUpdateMs(batteryUpdateMs);
        u.setCreationBy(creationBy);
        u.setCreationOnMs(creationOnMs);
        u.setUpdatedBy(updatedBy);
        u.setUpdatedOnMs(updatedOnMs);
        u.setBillingPeriodStartMs(billingPeriodStartMs);
        u.setBillingPeriodEndMs(billingPeriodEndMs);
        u.setBillingGroupId(billingGroupId);
        u.setDynamicLocation(dynamicLocation);
        u.setLocation(( location != null ) ? location.clone() : null);
        u.setDataEncrypted(dataEncrypted);
        u.setDataEncryptionKey(( dataEncryptionKey != null ) ? dataEncryptionKey.clone() : null);
        u.setCommunicationIds(new ArrayList<>());
        if ( communicationIds != null ) {
            for (DevAttribute communicationId : communicationIds) {
                u.getCommunicationIds().add(communicationId.clone());
            }
        }
        u.setAttributes(new ArrayList<>());
        if ( attributes != null ) {
            for (DevAttribute attribute : attributes) {
                u.getAttributes().add(attribute.clone());
            }
        }
        u.setAssociatedGroups(new ArrayList<>());
        if ( associatedGroups != null ) {
            for (DevGroupAssociated group : associatedGroups) {
                u.getAssociatedGroups().add(group.clone());
            }
        }
        return u;
    }

    // ========================================

    // Highest battery voltage accepted, in mV, above it the value is considered as invalid
    @Transient
    public static final int BATTERY_MAX_MV = 100_000;

    /**
     * Update the battery state of the device with the value of a family field marked as device characteristic.
     * Only the latest known value is kept: a value older than the last update is ignored. A voltage is stored in mV,
     * a level in percent.
     * @param value - value received for the battery field
     * @param unit - unit of the field (mV, V or percent)
     * @param timeMs - date of the value in MS since epoch
     * @return true when the device has been updated, false when the value is ignored (older, out of range, unit not battery)
     */
    public boolean updateBattery(double value, DeviceFamilyFieldUnit unit, long timeMs) {
        // A mains powered device has no battery, its state is fixed
        if ( isMainsPowered() ) return false;
        if ( unit == null || Double.isNaN(value) || Double.isInfinite(value) || timeMs <= 0 ) return false;
        // Keep the latest known value, frames can arrive out of order
        if ( timeMs < batteryUpdateMs ) return false;
        switch ( unit ) {
            case MILLI_VOLT, VOLT -> {
                double mv = ( unit == DeviceFamilyFieldUnit.VOLT ) ? value * 1000.0 : value;
                if ( mv < 0 || mv > BATTERY_MAX_MV ) return false;
                batteryLevel = (int) Math.round(mv);
            }
            case PERCENT -> {
                if ( value < 0 || value > 100 ) return false;
                batteryPercent = (int) Math.round(value);
            }
            default -> {
                return false;
            }
        }
        batteryUpdateMs = timeMs;
        return true;
    }

    /**
     * True when the device has no battery because it is powered by the mains
     * @return true when the battery type is MAINS_POWERED
     */
    public boolean isMainsPowered() {
        return batteryType != null && batteryType.isMainsPowered();
    }

    /**
     * Apply the battery rules after a battery type change. A mains powered device has no battery: level 100%, no
     * voltage, no capacity, no low level. A device leaving the mains power gets an unknown battery state, the fixed
     * 100% was not a measure.
     * @param previous - battery type before the change, null when unknown
     * @return true when a battery value has been modified
     */
    public boolean normalizeBattery(DeviceBatType previous) {
        if ( isMainsPowered() ) {
            boolean changed = batteryCapacity != 0 || batteryLowLevel != 0 || batteryLevel != 0 || batteryPercent != 100;
            batteryCapacity = 0;
            batteryLowLevel = 0;
            batteryLevel = 0;
            batteryPercent = 100;
            return changed;
        }
        if ( previous != null && previous.isMainsPowered() ) {
            batteryPercent = -1;
            batteryLevel = 0;
            batteryUpdateMs = 0;
            return true;
        }
        return false;
    }

    /**
     * Assign a device family to the device and copy its device defaults: battery type, capacity and low level, dynamic
     * location, data encryption flag, timezone. The family attributes are merged into the device attributes: a missing type is
     * added, an existing type gets the family keys (the values of a key defined by the family are replaced), the
     * other keys and types of the device are kept.
     * @param family - device family to apply, nothing is done when null
     */
    public void applyFamily(DeviceFamily family) {
        if ( family == null ) return;
        this.familyId = family.getId();
        DeviceBatType previousType = this.batteryType;
        this.batteryType = family.getBatteryType();
        this.batteryCapacity = family.getBatteryCapacity();
        this.batteryLowLevel = family.getBatteryLowLevel();
        normalizeBattery(previousType);
        this.dynamicLocation = family.isDynamicLocation();
        this.dataEncrypted = family.isDataEncrypted();
        this.timezone = family.getTimezone();

        if ( this.attributes == null ) this.attributes = new ArrayList<>();
        for ( DevAttribute fa : family.getAttributes() ) {
            DevAttribute existing = null;
            for ( DevAttribute a : this.attributes ) {
                if ( a.getType() != null && a.getType().equals(fa.getType()) ) {
                    existing = a;
                    break;
                }
            }
            if ( existing == null ) {
                this.attributes.add(fa.clone());
                continue;
            }
            if ( existing.getParams() == null ) existing.setParams(new ArrayList<>());
            for ( KeyValues kv : fa.getParams() ) {
                existing.getParams().removeIf(p -> p.getKey() != null && p.getKey().equals(kv.getKey()));
                existing.getParams().add(kv.clone());
            }
        }
    }

    // ========================================
    // Timezone and aggregation time

    // Timezone used when none is defined
    @Transient
    public static final String DEFAULT_TIMEZONE = "UTC";

    /**
     * Compute the aggregation time of a data: the local date and time of the device at the given instant, written as
     * if it was a UTC time. A search between 00:00 and 24:00 UTC on the aggregation time returns the data of the local
     * day of every device, whatever its timezone (e.g. Europe/Paris in summer: 2026-07-01 00:00 local = 2026-06-30
     * 22:00 UTC gets the aggregation time 2026-07-01 00:00).
     * On a DST change, the local hour repeated in autumn gets the data of 2 real hours, the hour skipped in spring is
     * empty: hourly aggregates of these days have 2 or 0 hours of data, daily aggregates are 25h / 23h long.
     * @param utcMs - real date of the data in MS since epoch (UTC)
     * @param timezone - IANA timezone id, UTC when null, empty or unknown
     * @return the aggregation time in MS since epoch
     */
    public static long toAggregationTimeMs(long utcMs, String timezone) {
        ZoneId zone;
        try {
            zone = ( timezone != null && !timezone.isEmpty() ) ? ZoneId.of(timezone) : ZoneOffset.UTC;
        } catch (DateTimeException x) {
            zone = ZoneOffset.UTC;
        }
        int offsetS = zone.getRules().getOffset(Instant.ofEpochMilli(utcMs)).getTotalSeconds();
        return utcMs + offsetS * 1000L;
    }

    /**
     * Compute the aggregation time of a data received by this device, see toAggregationTimeMs(utcMs, timezone)
     * @param utcMs - real date of the data in MS since epoch (UTC)
     * @return the aggregation time in MS since epoch
     */
    public long getAggregationTimeMs(long utcMs) {
        return toAggregationTimeMs(utcMs, getTimezone());
    }

    // ========================================
    // Public id

    // Size of the public id in bytes (16 hex characters)
    @Transient
    public static final int PUBLIC_ID_SIZE = 8;

    /**
     * Generate a new random public id: an hex string of 8 random bytes. Knowing it gives a public access to the device
     * (not yet implemented). Calling it again replaces the previous id, which is then revoked.
     * @return the generated public id
     */
    public String generatePublicId() {
        byte[] b = new byte[PUBLIC_ID_SIZE];
        new SecureRandom().nextBytes(b);
        this.publicId = HexCodingTools.bytesToHex(b).toLowerCase();
        return this.publicId;
    }

    // ========================================
    // Attributes encryption
    // The values of the attributes are encrypted with the device key when the device data are encrypted, except when
    // the key name starts with clear_ or chide_ (kept in clear to be searchable). An encrypted value is prefixed with
    // $ENC$ so the reading never depends on the current encryption state. Keys starting with hide_ or chide_ are
    // obfuscated for the users without the device write right.

    @Transient
    public static final String ENCRYPTED_ATTRIBUTE_PREFIX = "$ENC$";
    @Transient
    public static final String HIDDEN_ATTRIBUTE_VALUE = "********";

    /**
     * True when the attribute key is never encrypted (searchable)
     * @param key - attribute parameter key
     * @return true for keys starting with clear_ or chide_
     */
    public static boolean isClearAttributeKey(String key) {
        return key != null && ( key.startsWith("clear_") || key.startsWith("chide_") );
    }

    /**
     * True when the attribute value must be obfuscated for the users without the device write right
     * @param key - attribute parameter key
     * @return true for keys starting with hide_ or chide_
     */
    public static boolean isHiddenAttributeKey(String key) {
        return key != null && ( key.startsWith("hide_") || key.startsWith("chide_") );
    }

    /**
     * True when the attributes values of this device are encrypted on save: data encrypted and device key available
     * @param devicesKey - devices data encryption key from the configuration file
     * @return true when the values are encrypted
     */
    protected boolean attributesEncrypted(String devicesKey) {
        return this.dataEncrypted && hasDataEncryptionKey() && devicesKey != null && !devicesKey.isEmpty();
    }

    /**
     * Set the attributes of the device from clear values, encrypting them according to the current encryption state
     * @param clearAttributes - attributes with clear values, copied
     * @param devicesKey - devices data encryption key from the configuration file
     * @throws ITParseException - when a value can't be encrypted
     */
    public void setClearAttributes(List<DevAttribute> clearAttributes, String devicesKey) throws ITParseException {
        boolean encrypt = attributesEncrypted(devicesKey);
        ArrayList<DevAttribute> stored = new ArrayList<>();
        if ( clearAttributes != null ) {
            for ( DevAttribute a : clearAttributes ) {
                DevAttribute n = a.clone();
                for ( KeyValues kv : n.getParams() ) {
                    if ( !encrypt || isClearAttributeKey(kv.getKey()) || kv.getValues() == null ) continue;
                    ArrayList<String> values = new ArrayList<>();
                    for ( String v : kv.getValues() ) {
                        values.add( (v == null || v.startsWith(ENCRYPTED_ATTRIBUTE_PREFIX)) ? v : ENCRYPTED_ATTRIBUTE_PREFIX + encrypt(v, devicesKey) );
                    }
                    kv.setValues(values);
                }
                stored.add(n);
            }
        }
        this.attributes = stored;
    }

    /**
     * Get a copy of the attributes with the values decrypted. A value that can't be decrypted is returned empty.
     * @param devicesKey - devices data encryption key from the configuration file
     * @param obfuscateHidden - true to replace the values of the hide_ / chide_ keys
     * @return the decrypted attributes, never null
     */
    public ArrayList<DevAttribute> getClearAttributes(String devicesKey, boolean obfuscateHidden) {
        ArrayList<DevAttribute> r = new ArrayList<>();
        if ( this.attributes == null ) return r;
        for ( DevAttribute a : this.attributes ) {
            DevAttribute n = a.clone();
            for ( KeyValues kv : n.getParams() ) {
                if ( kv.getValues() == null ) continue;
                ArrayList<String> values = new ArrayList<>();
                for ( String v : kv.getValues() ) {
                    if ( obfuscateHidden && isHiddenAttributeKey(kv.getKey()) ) {
                        values.add(HIDDEN_ATTRIBUTE_VALUE);
                    } else if ( v != null && v.startsWith(ENCRYPTED_ATTRIBUTE_PREFIX) ) {
                        try {
                            values.add(decryptString(v.substring(ENCRYPTED_ATTRIBUTE_PREFIX.length()), devicesKey));
                        } catch (ITParseException x) {
                            log.error("[devices] Unable to decrypt an attribute value of device {}: {}", id, x.getMessage());
                            values.add("");
                        }
                    } else {
                        values.add(v);
                    }
                }
                kv.setValues(values);
            }
            r.add(n);
        }
        return r;
    }

    /**
     * Change the data encryption state of the device and convert the device structure data accordingly: the
     * attributes values and the location are encrypted or decrypted. The data already stored in the data module are
     * not modified. The device key is created when the encryption is enabled and the device has none.
     * @param encrypted - new encryption state
     * @param devicesKey - devices data encryption key from the configuration file
     * @return true when the state changed
     * @throws ITParseException - when the data can't be converted (missing or invalid key), the device is unchanged
     */
    public boolean switchDataEncryption(boolean encrypted, String devicesKey) throws ITParseException {
        if ( encrypted == this.dataEncrypted ) return false;
        if ( devicesKey == null || devicesKey.isEmpty() ) throw new ITParseException("dev-encryption-srvkey-invalid");

        // Read everything in clear with the current state, before changing anything
        ArrayList<DevAttribute> clearAttributes = getClearAttributes(devicesKey, false);
        DevLocation clearLocation = getLocation(devicesKey);
        boolean hadLocation = clearLocation.getLocationMs() > 0
                && GeolocationTools.isAValidCoordinate(clearLocation.getLatitude(), clearLocation.getLongitude());

        if ( encrypted && !hasDataEncryptionKey() ) createKey();

        // Keep the previous state to restore it on failure, the device is never left half converted
        ArrayList<DevAttribute> previousAttributes = this.attributes;
        DevLocation previousLocation = this.location;
        this.dataEncrypted = encrypted;
        try {
            setClearAttributes(clearAttributes, devicesKey);
            if ( hadLocation ) {
                // Rewrite the location in the new form, same date, from an empty location so it is not refused as older
                this.location = new DevLocation();
                if ( !updateLocation(
                        clearLocation.getLatitude(),
                        clearLocation.getLongitude(),
                        clearLocation.getAltitude(),
                        (double) clearLocation.getAccuracy(),
                        clearLocation.getLocationMs(),
                        devicesKey
                ) ) {
                    throw new ITParseException("dev-encryption-failed");
                }
            }
            // Floor and referential follow the new encryption state, even without coordinates
            if ( this.location != null ) setLocationContext(clearLocation.getFloor(), clearLocation.getReferential(), devicesKey);
        } catch (ITParseException x) {
            this.dataEncrypted = !encrypted;
            this.attributes = previousAttributes;
            this.location = previousLocation;
            throw x;
        }
        return true;
    }

    /**
     * Set the location context (floor and referential, like a building name). They are encrypted with the device key,
     * prefixed by $ENC$, when the device data are encrypted and both keys exist, otherwise stored in clear. An empty
     * value stays empty. Altitude and accuracy are not concerned (always in clear).
     * @param floor - floor, number or name, null for empty
     * @param referential - building / site name or custom map id, null for empty
     * @param devicesKey - devices data encryption key from the configuration file
     * @throws ITParseException - when the encryption fails, the location is unchanged
     */
    public void setLocationContext(String floor, String referential, String devicesKey) throws ITParseException {
        boolean encrypt = attributesEncrypted(devicesKey);
        String f = ( floor != null ) ? floor : "";
        String r = ( referential != null ) ? referential : "";
        // Compute both values before changing the location
        String storedFloor = ( encrypt && !f.isEmpty() ) ? ENCRYPTED_ATTRIBUTE_PREFIX + encrypt(f, devicesKey) : f;
        String storedRef = ( encrypt && !r.isEmpty() ) ? ENCRYPTED_ATTRIBUTE_PREFIX + encrypt(r, devicesKey) : r;
        if ( this.location == null ) this.location = new DevLocation();
        this.location.setFloor(storedFloor);
        this.location.setReferential(storedRef);
    }

    /**
     * Decrypt a floor / referential value according to its prefix
     * @param value - stored value, can be null
     * @param devicesKey - devices data encryption key from the configuration file
     * @return the clear value, empty when null
     * @throws ITParseException - when an encrypted value can't be decrypted
     */
    protected String decryptLocationText(String value, String devicesKey) throws ITParseException {
        if ( value == null ) return "";
        if ( !value.startsWith(ENCRYPTED_ATTRIBUTE_PREFIX) ) return value;
        return decryptString(value.substring(ENCRYPTED_ATTRIBUTE_PREFIX.length()), devicesKey);
    }

    // H3 resolution of the clear hex location (about 3m2) and of the encrypted one (about 1m2)
    @Transient
    public static final int LOCATION_H3_RESOLUTION = 14;
    @Transient
    public static final int LOCATION_H3_ENCRYPTED_RESOLUTION = 15;
    // Prefix of an encrypted hex location
    @Transient
    public static final String ENCRYPTED_LOCATION_PREFIX = "$";

    /**
     * Update the location of the device with the values of the family fields marked as position characteristic.
     * Only the latest known position is kept: a position older than the current one is ignored. The H3 hex location
     * is computed again.
     * When the device data are encrypted and a devices key is given, the coordinates are not stored (0,0): the H3 cell
     * (resolution 15) of the position is encrypted with the device key (devices key xor key of the device) and stored
     * in the hex location, prefixed by '$'. When the device key has not been created yet, the position is stored in clear.
     * Use getLocation(devicesKey) to read the position.
     * @param lat - latitude
     * @param lng - longitude
     * @param altitude - altitude in meters, null when not received (previous altitude reset to 0)
     * @param accuracyM - accuracy in meters, null when not received (reset to 0)
     * @param timeMs - date of the position in MS since epoch
     * @param devicesKey - devices data encryption key from the configuration file (devices.data.encryption.key)
     * @return true when the device has been updated, false when the position is ignored (older, invalid) or can't be encrypted
     */
    public boolean updateLocation(double lat, double lng, Double altitude, Double accuracyM, long timeMs, String devicesKey) {
        if ( timeMs <= 0 || Double.isNaN(lat) || Double.isNaN(lng) ) return false;
        if ( lat < -90 || lat > 90 || lng < -180 || lng > 180 ) return false;
        // A position at 0,0 is the default value of most GPS without fix
        if ( !GeolocationTools.isAValidCoordinate(lat, lng) ) return false;
        // Keep the latest known position, frames can arrive out of order
        if ( location != null && timeMs < location.getLocationMs() ) return false;

        // Without a device key (not created yet), the position is stored in clear
        boolean encrypt = this.isDataEncrypted() && hasDataEncryptionKey() && devicesKey != null && !devicesKey.isEmpty();
        String hex = "";
        try {
            H3Core h3 = H3Core.newInstance();
            if ( encrypt ) {
                // Compute everything before changing the device, an encryption failure leaves the location unchanged
                hex = ENCRYPTED_LOCATION_PREFIX + encrypt(h3.latLngToCellAddress(lat, lng, LOCATION_H3_ENCRYPTED_RESOLUTION), devicesKey);
            } else {
                hex = h3.latLngToCellAddress(lat, lng, LOCATION_H3_RESOLUTION);
            }
        } catch (IOException ioException) {
            log.error("[devices] Unable to create H3Core instance", ioException);
            // The encrypted position can't be stored without its cell, the clear one is stored without hex location
            if ( encrypt ) return false;
        } catch (ITParseException x) {
            log.error("[devices] Unable to encrypt the location of device {}: {}", id, x.getMessage());
            return false;
        }

        if ( location == null ) location = new DevLocation();
        location.setLatitude( encrypt ? 0.0 : lat );
        location.setLongitude( encrypt ? 0.0 : lng );
        location.setHexLocation(hex);
        location.setAltitude( (altitude != null && Double.isFinite(altitude)) ? altitude : 0 );
        location.setAccuracy( (accuracyM != null && Double.isFinite(accuracyM) && accuracyM >= 0) ? (int) Math.round(accuracyM) : 0 );
        location.setLocationMs(timeMs);
        return true;
    }

    /**
     * Get the location of the device with all the fields completed. When the location is encrypted, the position is
     * decrypted: latitude / longitude are the center of the encrypted H3 cell (resolution 15, about 0.5m from the
     * received position) and the hex location is the clear cell of this position at resolution 14, like a clear location.
     * The device location is not modified, a copy is returned.
     * @param devicesKey - devices data encryption key from the configuration file (devices.data.encryption.key),
     *                     only used when the location is encrypted
     * @return a copy of the location, clear; an empty location (0,0, date 0) when the device has none
     * @throws ITParseException - when the location is encrypted and can't be decrypted (missing or wrong key)
     */
    public DevLocation getLocation(String devicesKey) throws ITParseException {
        DevLocation r = ( location != null ) ? location.clone() : new DevLocation();
        // Floor and referential are decrypted according to their own prefix, whatever the coordinates encryption
        r.setReferential(decryptLocationText(r.getReferential(), devicesKey));
        r.setFloor(decryptLocationText(r.getFloor(), devicesKey));
        // The hex getter computes the clear hex when missing, null when there is no valid position
        String hex = r.getHexLocation();
        if ( hex == null || !hex.startsWith(ENCRYPTED_LOCATION_PREFIX) ) return r;

        String cell = decryptString(hex.substring(ENCRYPTED_LOCATION_PREFIX.length()), devicesKey);
        try {
            H3Core h3 = H3Core.newInstance();
            // A wrong key produces a random string, not a valid cell
            if ( !h3.isValidCell(cell) ) throw new ITParseException("dev-decryption-failed");
            LatLng center = h3.cellToLatLng(cell);
            r.setLatitude(center.lat);
            r.setLongitude(center.lng);
            // H3 children are not fully contained in their parent: compute the clear cell from the position
            r.setHexLocation(h3.latLngToCellAddress(center.lat, center.lng, LOCATION_H3_RESOLUTION));
        } catch (IOException ioException) {
            log.error("[devices] Unable to create H3Core instance", ioException);
            throw new ITParseException("dev-decryption-failed");
        } catch (IllegalArgumentException x) {
            throw new ITParseException("dev-decryption-failed");
        }
        return r;
    }

    // ========================================

    /**
     * Add a Communication Parameter, search for existing type, if exists, add the key/value into it
     * if not existing, create it.
     * @param type
     * @param key
     * @param value
     */
    public void addOneCommunicationId( String type, String key, String value ) {
        if ( this.getCommunicationIds() == null ) this.setCommunicationIds(new ArrayList<>());
        try {
            DevAttribute a = DevAttribute.getByType(this.getCommunicationIds(), type);
            a.upsertOneSimpleParam(key, value);
        } catch (ITNotFoundException x) {
            // to be created
            this.getCommunicationIds().add(DevAttribute.newDevAttribute(type, key, value));
        }
    }

    // ========================================
    // Attributes

    /**
     * Update or insert an attribute, if the attribute is already existing with same value, return false.
     * Return true when the structure has been changed.
     * @param type
     * @param key
     * @param value
     * @return
     */
    public boolean upsertAttribute(String type, String key, String value) {
        if (this.getAttributes() == null) this.setAttributes(new ArrayList<>());
        try {
            DevAttribute a = DevAttribute.getByType(this.getAttributes(), type);
            return a.upsertOneSimpleParam(key, value);
        } catch (ITNotFoundException x) {
            // to be created
            this.getAttributes().add(DevAttribute.newDevAttribute(type, key, value));
            return true;
        }
    }

    public List<String> getAttributeValues(String type, String key) throws ITNotFoundException {
        if (this.getAttributes() == null) throw new ITNotFoundException("device-attribute-type-not-found");
        try {
            return DevAttribute.getByTypeAndKey(this.getAttributes(), type, key);
        } catch (ITNotFoundException x) {
            throw new ITNotFoundException("device-attribute-not-found");
        }
    }

    public String getAttributeValue(String type, String key) throws ITNotFoundException, ITTooManyException {
        List<String> values = this.getAttributeValues(type, key);
        if ( values.size() != 1 ) throw new ITTooManyException("device-attribute-too-many-values");
        return values.getFirst();
    }

    // =======================================
    // Groups

    public boolean isInGroup(String shortId) {
        if ( this.associatedGroups == null ) return false;
        for ( DevGroupAssociated g : this.associatedGroups ) {
            if ( g.getGroupId().equals(shortId) ) {
                return true;
            }
        }
        return false;
    }

    public void associateToGroup(String shortId) {
        if ( this.associatedGroups == null ) this.associatedGroups = new ArrayList<>();
        for ( DevGroupAssociated g : this.associatedGroups ) {
            if ( g.getGroupId().equals(shortId) ) {
                // already associated
                return;
            }
        }
        // not existing
        this.associatedGroups.add(DevGroupAssociated.newGroupAssociated(shortId));
    }

    public void disassociateGroup(String shortId) {
        if ( this.associatedGroups == null ) return;
        ArrayList<DevGroupAssociated> _gs = new ArrayList<>();
        for ( DevGroupAssociated g : this.associatedGroups ) {
            if ( !g.getGroupId().equals(shortId) ) {
                _gs.add(g);
            }
        }
        // not existing
        this.associatedGroups=_gs;
    }


    public void associateToUserGroup(String userLogin) {
        associateToGroup("user_"+userLogin);
    }

    public void disassociateUserGroup(String userLogin) {
        disassociateGroup("user_"+userLogin);
    }



    // ========================================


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

    public ArrayList<DevHardwareId> getHardwareIds() {
        return hardwareIds;
    }

    public void setHardwareIds(ArrayList<DevHardwareId> hardwareIds) {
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

    public DeviceState getDevState() {
        return devState;
    }

    public void setDevState(DeviceState devState) {
        this.devState = devState;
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

    public String getTimezone() {
        // Devices created before the timezone support are in UTC
        return ( timezone != null && !timezone.isEmpty() ) ? timezone : DEFAULT_TIMEZONE;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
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

    public long getBillingPeriodStartMs() {
        return billingPeriodStartMs;
    }

    public void setBillingPeriodStartMs(long billingPeriodStartMs) {
        this.billingPeriodStartMs = billingPeriodStartMs;
    }

    public long getBillingPeriodEndMs() {
        return billingPeriodEndMs;
    }

    public void setBillingPeriodEndMs(long billingPeriodEndMs) {
        this.billingPeriodEndMs = billingPeriodEndMs;
    }

    public String getBillingGroupId() {
        return billingGroupId;
    }

    public void setBillingGroupId(String billingGroupId) {
        this.billingGroupId = billingGroupId;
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

    @JsonIgnore
    public byte[] getDataEncryptionKey() {
        return dataEncryptionKey;
    }

    @JsonIgnore
    public void setDataEncryptionKey(byte[] dataEncryptionKey) {
        this.dataEncryptionKey = dataEncryptionKey;
    }

    public ArrayList<DevAttribute> getCommunicationIds() {
        return communicationIds;
    }

    public void setCommunicationIds(ArrayList<DevAttribute> communicationIds) {
        this.communicationIds = communicationIds;
    }

    public ArrayList<DevAttribute> getAttributes() {
        return attributes;
    }

    public void setAttributes(ArrayList<DevAttribute> attributes) {
        this.attributes = attributes;
    }

    public ArrayList<DevGroupAssociated> getAssociatedGroups() {
        return associatedGroups;
    }

    public void setAssociatedGroups(ArrayList<DevGroupAssociated> associatedGroups) {
        this.associatedGroups = associatedGroups;
    }

    public DevSubState getSubState() {
        return subState;
    }

    public void setSubState(DevSubState subState) {
        this.subState = subState;
    }

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public ArrayList<String> getTags() {
        return tags;
    }

    public void setTags(ArrayList<String> tags) {
        this.tags = tags;
    }

    public String getFuotaProtocolId() {
        return fuotaProtocolId;
    }

    public void setFuotaProtocolId(String fuotaProtocolId) {
        this.fuotaProtocolId = fuotaProtocolId;
    }

    public long getLastMetadataVerificationMs() {
        return lastMetadataVerificationMs;
    }

    public void setLastMetadataVerificationMs(long lastMetadataVerificationMs) {
        this.lastMetadataVerificationMs = lastMetadataVerificationMs;
    }
}
