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

import com.disk91.common.tools.EncryptionHelper;
import com.disk91.devices.interfaces.DeviceFamilyFieldUnit;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceHistory;
import com.uber.h3core.H3Core;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Device characteristics: last known battery voltage / level and position (clear or encrypted)
 */
public class DeviceCharacteristicTests {

    @Test
    public void testNewDeviceUnknownBattery() {
        Device d = Device.newDevice("test");
        assertEquals(0, d.getBatteryLevel());
        assertEquals(-1, d.getBatteryPercent(), "level unknown");
        assertEquals(0, d.getBatteryUpdateMs());
    }

    @Test
    public void testUpdateUnits() {
        Device d = Device.newDevice("test");
        assertTrue(d.updateBattery(3600, DeviceFamilyFieldUnit.MILLI_VOLT, 1000));
        assertEquals(3600, d.getBatteryLevel());
        assertTrue(d.updateBattery(3.3004, DeviceFamilyFieldUnit.VOLT, 2000));
        assertEquals(3300, d.getBatteryLevel(), "volt converted in mV");
        assertTrue(d.updateBattery(87.6, DeviceFamilyFieldUnit.PERCENT, 3000));
        assertEquals(88, d.getBatteryPercent());
        assertEquals(3300, d.getBatteryLevel(), "voltage kept on level update");
        assertEquals(3000, d.getBatteryUpdateMs());
    }

    @Test
    public void testLatestValueKept() {
        Device d = Device.newDevice("test");
        assertTrue(d.updateBattery(3600, DeviceFamilyFieldUnit.MILLI_VOLT, 5000));
        // Older frame received later is ignored
        assertFalse(d.updateBattery(3000, DeviceFamilyFieldUnit.MILLI_VOLT, 4000));
        assertEquals(3600, d.getBatteryLevel());
        assertEquals(5000, d.getBatteryUpdateMs());
        // Same date accepted (voltage and level from the same frame)
        assertTrue(d.updateBattery(50, DeviceFamilyFieldUnit.PERCENT, 5000));
        assertEquals(50, d.getBatteryPercent());
    }

    @Test
    public void testInvalidValues() {
        Device d = Device.newDevice("test");
        assertFalse(d.updateBattery(101, DeviceFamilyFieldUnit.PERCENT, 1000));
        assertFalse(d.updateBattery(-1, DeviceFamilyFieldUnit.PERCENT, 1000));
        assertFalse(d.updateBattery(-5, DeviceFamilyFieldUnit.MILLI_VOLT, 1000));
        assertFalse(d.updateBattery(Device.BATTERY_MAX_MV + 1, DeviceFamilyFieldUnit.MILLI_VOLT, 1000));
        assertFalse(d.updateBattery(Double.NaN, DeviceFamilyFieldUnit.VOLT, 1000));
        assertFalse(d.updateBattery(Double.POSITIVE_INFINITY, DeviceFamilyFieldUnit.VOLT, 1000));
        assertFalse(d.updateBattery(25, DeviceFamilyFieldUnit.CELSIUS, 1000), "not a battery unit");
        assertFalse(d.updateBattery(25, null, 1000));
        assertFalse(d.updateBattery(25, DeviceFamilyFieldUnit.PERCENT, 0), "no date");
        assertEquals(-1, d.getBatteryPercent());
        assertEquals(0, d.getBatteryLevel());
        assertEquals(0, d.getBatteryUpdateMs(), "rejected values do not move the date");
    }

    @Test
    public void testCopies() {
        Device d = Device.newDevice("test");
        d.updateBattery(3600, DeviceFamilyFieldUnit.MILLI_VOLT, 1000);
        d.updateBattery(42, DeviceFamilyFieldUnit.PERCENT, 1000);
        Device c = d.clone();
        assertEquals(42, c.getBatteryPercent());
        assertEquals(1000, c.getBatteryUpdateMs());
        DeviceHistory h = DeviceHistory.getDeviceHistory(d, DeviceHistoryReason.values()[0]);
        assertEquals(3600, h.getBatteryLevel());
        assertEquals(42, h.getBatteryPercent());
        assertEquals(1000, h.getBatteryUpdateMs());
    }

    // ==========================================================================
    // Position

    private static final String SERVER_KEY = "d5b504d560363cfe33890c4f5343f387";

    private static String deviceIv() throws Exception {
        Field f = Device.class.getDeclaredField("IV");
        f.setAccessible(true);
        return (String) f.get(null);
    }

    @Test
    public void testUpdateLocationClear() throws Exception {
        Device d = Device.newDevice("test");
        assertFalse(d.isDataEncrypted());
        assertTrue(d.updateLocation(45.75, 4.85, 170.4, 12.6, 1000, SERVER_KEY), "not encrypted device, key ignored");
        assertEquals(45.75, d.getLocation().getLatitude());
        assertEquals(4.85, d.getLocation().getLongitude());
        assertEquals(170.4, d.getLocation().getAltitude());
        assertEquals(13, d.getLocation().getAccuracy());
        assertEquals(1000, d.getLocation().getLocationMs());
        assertEquals(H3Core.newInstance().latLngToCellAddress(45.75, 4.85, 14), d.getLocation().getHexLocation(), "clear H3 resolution 14");

        // Older position ignored, newer without altitude / accuracy resets them
        assertFalse(d.updateLocation(10, 10, null, null, 500, null));
        assertEquals(45.75, d.getLocation().getLatitude());
        assertTrue(d.updateLocation(46, 5, null, null, 2000, null));
        assertEquals(46, d.getLocation().getLatitude());
        assertEquals(0, d.getLocation().getAltitude());
        assertEquals(0, d.getLocation().getAccuracy());
    }

    @Test
    public void testUpdateLocationInvalid() {
        Device d = Device.newDevice("test");
        assertTrue(d.updateLocation(46, 5, null, null, 2000, null));
        assertFalse(d.updateLocation(0, 0, null, null, 3000, null), "no GPS fix");
        assertFalse(d.updateLocation(91, 5, null, null, 3000, null));
        assertFalse(d.updateLocation(45, 181, null, null, 3000, null));
        assertFalse(d.updateLocation(Double.NaN, 5, null, null, 3000, null));
        assertFalse(d.updateLocation(45, 5, null, null, 0, null));
        assertEquals(46, d.getLocation().getLatitude());
        assertEquals(2000, d.getLocation().getLocationMs());

        // Missing location structure is created
        d.setLocation(null);
        assertTrue(d.updateLocation(45, 5, null, null, 4000, null));
        assertNotNull(d.getLocation());
        assertEquals(45, d.getLocation().getLatitude());
    }

    @Test
    public void testUpdateLocationEncrypted() throws Exception {
        Device d = Device.newDevice("test");
        d.setDataEncrypted(true);
        assertTrue(d.updateLocation(45.75, 4.85, 170.4, 12.6, 1000, SERVER_KEY));

        // Coordinates are not stored, the hex location is encrypted with the server key
        assertEquals(0.0, d.getLocation().getLatitude());
        assertEquals(0.0, d.getLocation().getLongitude());
        assertEquals(1000, d.getLocation().getLocationMs());
        String hex = d.getLocation().getHexLocation();
        assertTrue(hex.startsWith("$"), "encrypted marker");
        String expected = H3Core.newInstance().latLngToCellAddress(45.75, 4.85, 15);
        assertNotEquals("$" + expected, hex);
        assertEquals(expected, EncryptionHelper.decrypt(hex.substring(1), deviceIv(), SERVER_KEY),
                "hex location of the received position (resolution 15)");
        assertNotEquals(expected, EncryptionHelper.decrypt(hex.substring(1), deviceIv(), "00112233445566778899aabbccddeeff"),
                "another key can't read the position");

        // The latest position still wins, older one ignored
        assertFalse(d.updateLocation(10, 10, null, null, 500, SERVER_KEY));
        assertEquals(hex, d.getLocation().getHexLocation());
        assertTrue(d.updateLocation(48.85, 2.35, null, null, 2000, SERVER_KEY));
        assertEquals(H3Core.newInstance().latLngToCellAddress(48.85, 2.35, 15),
                EncryptionHelper.decrypt(d.getLocation().getHexLocation().substring(1), deviceIv(), SERVER_KEY));
    }

    @Test
    public void testUpdateLocationEncryptedWithoutKey() throws Exception {
        // Device encryption enabled but no server key configured: stored in clear
        Device d = Device.newDevice("test");
        d.setDataEncrypted(true);
        assertTrue(d.updateLocation(45.75, 4.85, null, null, 1000, null));
        assertEquals(45.75, d.getLocation().getLatitude());
        assertFalse(d.getLocation().getHexLocation().startsWith("$"));
        assertTrue(d.updateLocation(45.76, 4.86, null, null, 2000, ""));
        assertEquals(45.76, d.getLocation().getLatitude());
        assertEquals(H3Core.newInstance().latLngToCellAddress(45.76, 4.86, 14), d.getLocation().getHexLocation());
    }
}
