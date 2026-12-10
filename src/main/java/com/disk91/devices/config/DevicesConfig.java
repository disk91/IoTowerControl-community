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

package com.disk91.devices.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

@Configuration
@PropertySource(value = {"file:configuration/devices.properties"}, ignoreResourceNotFound = true)
public class DevicesConfig {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // ----------------------------------------------
    // Common setup
    // ----------------------------------------------

    // Service Id used for multi-instance environment, must be different for every instances
    @Value("${common.service.id:83DZqvwbXzmtllVq}")
    protected String commonServiceId;
    public String getCommonServiceId() {
        return (commonServiceId.isEmpty())?"83DZqvwbXzmtllVq":commonServiceId;
    }

    @Value("${devices.intracom.medium:memory}")
    protected String devicesIntracomMedium;
    public String getDevicesIntracomMedium() {
        return devicesIntracomMedium;
    }


    // --------------------------------------------
    // Device Cache
    // --------------------------------------------

    @Value("${devices.cache.max.size:1000}")
    protected int devicesCacheMaxSize;
    public int getDevicesCacheMaxSize() {
        return devicesCacheMaxSize;
    }

    @Value("${devices.cache.expiration_s:0}")
    protected int devicesCacheExpiration;
    public int getDevicesCacheExpiration() {
        return devicesCacheExpiration;
    }

    @Value("${devices.cache.log.period:PT24H}")
    protected String devicesCacheLogPeriod;
    public String getDevicesCacheLogPeriod() {
        return devicesCacheLogPeriod;
    }


    // --------------------------------------------
    // Device NwkId Cache
    // --------------------------------------------

    @Value("${devices.nwkid.cache.max.size:1000}")
    protected int devicesNwkIdCacheMaxSize;
    public int getDevicesNwkIdCacheMaxSize() {
        return devicesNwkIdCacheMaxSize;
    }

    @Value("${devices.nwkid.cache.expiration_s:0}")
    protected int devicesNwkIdCacheExpiration;
    public int getDevicesNwkIdCacheExpiration() {
        return devicesNwkIdCacheExpiration;
    }

    @Value("${devices.nwkid.cache.log.period:PT24H}")
    protected String devicesNwkIdCacheLogPeriod;
    public String getDevicesNwkIdCacheLogPeriod() {
        return devicesNwkIdCacheLogPeriod;
    }


    // --------------------------------------------
    // Device Family Cache
    // --------------------------------------------

    @Value("${devices.family.cache.max.size:500}")
    protected int devicesFamilyCacheMaxSize;
    public int getDevicesFamilyCacheMaxSize() {
        return devicesFamilyCacheMaxSize;
    }

    @Value("${devices.family.cache.expiration_s:0}")
    protected int devicesFamilyCacheExpiration;
    public int getDevicesFamilyCacheExpiration() {
        return devicesFamilyCacheExpiration;
    }

    @Value("${devices.family.cache.log.period:PT24H}")
    protected String devicesFamilyCacheLogPeriod;
    public String getDevicesFamilyCacheLogPeriod() {
        return devicesFamilyCacheLogPeriod;
    }


    // --------------------------------------------
    // Device Family validation rules
    // --------------------------------------------

    @Value("${devices.family.name.max.length:100}")
    protected int devicesFamilyNameMaxLength;
    public int getDevicesFamilyNameMaxLength() {
        return devicesFamilyNameMaxLength;
    }

    @Value("${devices.family.description.max.length:2000}")
    protected int devicesFamilyDescriptionMaxLength;
    public int getDevicesFamilyDescriptionMaxLength() {
        return devicesFamilyDescriptionMaxLength;
    }

    @Value("${devices.family.icon.max.length:64}")
    protected int devicesFamilyIconMaxLength;
    public int getDevicesFamilyIconMaxLength() {
        return devicesFamilyIconMaxLength;
    }

    @Value("${devices.family.shared.max.groups:20}")
    protected int devicesFamilySharedMaxGroups;
    public int getDevicesFamilySharedMaxGroups() {
        return devicesFamilySharedMaxGroups;
    }

    @Value("${devices.family.fields.max:200}")
    protected int devicesFamilyFieldsMax;
    public int getDevicesFamilyFieldsMax() {
        return devicesFamilyFieldsMax;
    }

    @Value("${devices.family.field.name.max.length:64}")
    protected int devicesFamilyFieldNameMaxLength;
    public int getDevicesFamilyFieldNameMaxLength() {
        return devicesFamilyFieldNameMaxLength;
    }

    @Value("${devices.family.field.description.max.length:500}")
    protected int devicesFamilyFieldDescriptionMaxLength;
    public int getDevicesFamilyFieldDescriptionMaxLength() {
        return devicesFamilyFieldDescriptionMaxLength;
    }

    @Value("${devices.family.tags.max:20}")
    protected int devicesFamilyTagsMax;
    public int getDevicesFamilyTagsMax() {
        return devicesFamilyTagsMax;
    }

    @Value("${devices.family.tag.max.length:32}")
    protected int devicesFamilyTagMaxLength;
    public int getDevicesFamilyTagMaxLength() {
        return devicesFamilyTagMaxLength;
    }

    @Value("${devices.family.hierarchy.max.length:64}")
    protected int devicesFamilyHierarchyMaxLength;
    public int getDevicesFamilyHierarchyMaxLength() {
        return devicesFamilyHierarchyMaxLength;
    }

    @Value("${devices.family.hierarchy.types.max:10}")
    protected int devicesFamilyHierarchyTypesMax;
    public int getDevicesFamilyHierarchyTypesMax() {
        return devicesFamilyHierarchyTypesMax;
    }

    // Device default attributes defined in a family
    @Value("${devices.family.attributes.max:20}")
    protected int devicesFamilyAttributesMax;
    public int getDevicesFamilyAttributesMax() {
        return devicesFamilyAttributesMax;
    }

    @Value("${devices.family.attribute.params.max:20}")
    protected int devicesFamilyAttributeParamsMax;
    public int getDevicesFamilyAttributeParamsMax() {
        return devicesFamilyAttributeParamsMax;
    }

    @Value("${devices.family.attribute.values.max:10}")
    protected int devicesFamilyAttributeValuesMax;
    public int getDevicesFamilyAttributeValuesMax() {
        return devicesFamilyAttributeValuesMax;
    }

    @Value("${devices.family.attribute.value.max.length:256}")
    protected int devicesFamilyAttributeValueMaxLength;
    public int getDevicesFamilyAttributeValueMaxLength() {
        return devicesFamilyAttributeValueMaxLength;
    }

    @Value("${devices.family.search.default.page.size:50}")
    protected int devicesFamilySearchDefaultPageSize;
    public int getDevicesFamilySearchDefaultPageSize() {
        return devicesFamilySearchDefaultPageSize;
    }

    @Value("${devices.family.search.max.page.size:200}")
    protected int devicesFamilySearchMaxPageSize;
    public int getDevicesFamilySearchMaxPageSize() {
        return devicesFamilySearchMaxPageSize;
    }

    // Device search / list page sizes
    @Value("${devices.device.search.default.page.size:50}")
    protected int devicesDeviceSearchDefaultPageSize;
    public int getDevicesDeviceSearchDefaultPageSize() {
        return devicesDeviceSearchDefaultPageSize;
    }

    @Value("${devices.device.search.max.page.size:200}")
    protected int devicesDeviceSearchMaxPageSize;
    public int getDevicesDeviceSearchMaxPageSize() {
        return devicesDeviceSearchMaxPageSize;
    }

    // Max number of devices returned by the light name list of a group
    @Value("${devices.device.names.max.size:1000}")
    protected int devicesDeviceNamesMaxSize;
    public int getDevicesDeviceNamesMaxSize() {
        return devicesDeviceNamesMaxSize;
    }

    // Max number of groups a device can be associated with
    @Value("${devices.device.groups.max:32}")
    protected int devicesDeviceGroupsMax;
    public int getDevicesDeviceGroupsMax() {
        return devicesDeviceGroupsMax;
    }

    // Max number of hardware ids of a device
    @Value("${devices.device.hardwareids.max:16}")
    protected int devicesDeviceHardwareIdsMax;
    public int getDevicesDeviceHardwareIdsMax() {
        return devicesDeviceHardwareIdsMax;
    }

    // Max length of the device identifiers (customer id, near field id, hardware id...)
    @Value("${devices.device.id.max.length:128}")
    protected int devicesDeviceIdMaxLength;
    public int getDevicesDeviceIdMaxLength() {
        return devicesDeviceIdMaxLength;
    }

    // Max number of tags returned by the tag list API (search helper)
    @Value("${devices.family.tags.list.max:500}")
    protected int devicesFamilyTagsListMax;
    public int getDevicesFamilyTagsListMax() {
        return devicesFamilyTagsListMax;
    }

    // ----------------------------------------------
    // Device data encryption
    // ----------------------------------------------

    // Server key combined with each device key to encrypt the data fields (16 bytes, 32 hex characters)
    @Value("${devices.data.encryption.key:06d5741398e30772278d14c5e5c4a43e}")
    protected String devicesDataEncryptionKey;
    public String getDevicesDataEncryptionKey() {
        return devicesDataEncryptionKey;
    }

    /**
     * Verify the data encryption key format at startup, the encryption fails with an invalid key
     */
    @PostConstruct
    private void checkDataEncryptionKey() {
        if ( devicesDataEncryptionKey == null || !devicesDataEncryptionKey.matches("^[0-9a-fA-F]{32}$") ) {
            log.error("[devices] devices.data.encryption.key must be 32 hexadecimal characters, the device data encryption will fail");
        }
    }

}
