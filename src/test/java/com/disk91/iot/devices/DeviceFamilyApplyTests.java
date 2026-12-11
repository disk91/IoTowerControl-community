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
package com.disk91.iot.devices;

import com.disk91.common.interfaces.KeyValues;
import com.disk91.devices.interfaces.DeviceBatType;
import com.disk91.devices.interfaces.DeviceFamilyScope;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Device defaults of a device family copied into a device (Device.applyFamily)
 */
public class DeviceFamilyApplyTests {

    private KeyValues kv(String key, String... values) {
        KeyValues k = new KeyValues();
        k.setKey(key);
        k.setValues(new ArrayList<>(List.of(values)));
        return k;
    }

    private DevAttribute attr(String type, KeyValues... params) {
        DevAttribute a = new DevAttribute();
        a.setType(type);
        a.setParams(new ArrayList<>(List.of(params)));
        return a;
    }

    private DeviceFamily family() {
        DeviceFamily f = DeviceFamily.newDeviceFamily("owner", DeviceFamilyScope.PERSONAL, 1);
        f.setId("fam-1");
        f.setBatteryType(DeviceBatType.LITHIUM_ION_3V6);
        f.setBatteryCapacity(2600);
        f.setBatteryLowLevel(3300);
        f.setDynamicLocation(true);
        f.setDataEncrypted(true);
        f.getAttributes().add(attr("site", kv("building", "B1"), kv("floor", "3")));
        f.setTimezone("Europe/Paris");
        return f;
    }

    @Test
    public void testApplyDefaults() {
        Device d = Device.newDevice("test");
        d.applyFamily(family());
        assertEquals("fam-1", d.getFamilyId());
        assertEquals(DeviceBatType.LITHIUM_ION_3V6, d.getBatteryType());
        assertEquals(2600, d.getBatteryCapacity());
        assertEquals(3300, d.getBatteryLowLevel());
        assertTrue(d.isDynamicLocation());
        assertTrue(d.isDataEncrypted());
        assertEquals("Europe/Paris", d.getTimezone());
        assertEquals(1, d.getAttributes().size());
        assertEquals("site", d.getAttributes().getFirst().getType());
        assertEquals(2, d.getAttributes().getFirst().getParams().size());
    }

    @Test
    public void testAttributesCopiedNotShared() {
        DeviceFamily f = family();
        Device d = Device.newDevice("test");
        d.applyFamily(f);
        d.getAttributes().getFirst().getParams().getFirst().getValues().set(0, "changed");
        assertEquals("B1", f.getAttributes().getFirst().getParams().getFirst().getValues().getFirst());
    }

    @Test
    public void testAttributesMerge() throws Exception {
        Device d = Device.newDevice("test");
        // Attributes pushed by other modules are kept
        d.upsertAttribute("billing", "plan", "basic");
        d.getAttributes().add(attr("site", kv("building", "OLD"), kv("room", "12")));
        d.applyFamily(family());

        assertEquals(2, d.getAttributes().size());
        assertEquals(List.of("basic"), d.getAttributeValues("billing", "plan"));
        assertEquals(List.of("B1"), d.getAttributeValues("site", "building"), "family value replaces the key");
        assertEquals(List.of("3"), d.getAttributeValues("site", "floor"), "family key added");
        assertEquals(List.of("12"), d.getAttributeValues("site", "room"), "device key kept");

        // Applied twice: no duplicate
        d.applyFamily(family());
        assertEquals(2, d.getAttributes().size());
        assertEquals(3, DevAttribute.getByType(d.getAttributes(), "site").getParams().size());
    }

    @Test
    public void testApplyNullAndEmpty() {
        Device d = Device.newDevice("test");
        d.applyFamily(null);
        assertEquals("", d.getFamilyId());
        assertEquals(DeviceBatType.UNKNOWN_BATTERY_TYPE, d.getBatteryType());

        // Family without defaults (old document)
        DeviceFamily old = new DeviceFamily();
        old.setId("old");
        d.setAttributes(null);
        d.applyFamily(old);
        assertEquals("old", d.getFamilyId());
        assertEquals("UTC", d.getTimezone(), "old family without timezone");
        assertEquals(DeviceBatType.UNKNOWN_BATTERY_TYPE, d.getBatteryType());
        assertNotNull(d.getAttributes());
        assertTrue(d.getAttributes().isEmpty());
    }
    @Test
    public void testMainsPowered() {
        // Family defaults: no capacity, no low level
        DeviceFamily f = family();
        f.setBatteryType(DeviceBatType.MAINS_POWERED);
        f.normalizeBattery();
        assertEquals(0, f.getBatteryCapacity());
        assertEquals(0, f.getBatteryLowLevel());

        // Device: 100%, no voltage, no capacity, no low level, measures ignored
        Device d = Device.newDevice("test");
        d.setBatteryLevel(3600);
        d.applyFamily(family());
        d.setBatteryCapacity(2600);
        f.setBatteryCapacity(2600);
        d.applyFamily(f);
        assertTrue(d.isMainsPowered());
        assertEquals(100, d.getBatteryPercent());
        assertEquals(0, d.getBatteryLevel());
        assertEquals(0, d.getBatteryCapacity());
        assertEquals(0, d.getBatteryLowLevel());
        assertFalse(d.updateBattery(3.1, com.disk91.devices.interfaces.DeviceFamilyFieldUnit.VOLT, 10));
        assertFalse(d.updateBattery(50, com.disk91.devices.interfaces.DeviceFamilyFieldUnit.PERCENT, 10));
        assertEquals(100, d.getBatteryPercent());
        assertFalse(d.normalizeBattery(null));

        // Back to a battery: the state becomes unknown
        d.applyFamily(family());
        assertFalse(d.isMainsPowered());
        assertEquals(-1, d.getBatteryPercent());
        assertEquals(0, d.getBatteryUpdateMs());
        assertEquals(2600, d.getBatteryCapacity());
        assertTrue(d.updateBattery(3.1, com.disk91.devices.interfaces.DeviceFamilyFieldUnit.VOLT, 10));
        assertEquals(3100, d.getBatteryLevel());
    }

    @Test
    public void testCloneWithMissingLists() {
        // Partial documents (stored without some lists) must be cloned, the device cache clones every device read
        Device d = Device.newDevice("test");
        d.setHardwareIds(null);
        d.setCommunicationIds(null);
        d.setAttributes(null);
        d.setAssociatedGroups(null);
        d.setLocation(null);
        Device c = d.clone();
        assertTrue(c.getHardwareIds().isEmpty());
        assertTrue(c.getCommunicationIds().isEmpty());
        assertTrue(c.getAttributes().isEmpty());
        assertTrue(c.getAssociatedGroups().isEmpty());
    }

}
