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

import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceHistory;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the device data encryption: key creation, String / int / double round trips, key isolation
 * between devices and server keys, key never serialized.
 */
public class DeviceEncryptionTests {

    private static final String SERVER_KEY = "d5b504d560363cfe33890c4f5343f387";
    private static final String OTHER_SERVER_KEY = "00112233445566778899aabbccddeeff";

    private void assertSlug(String slug, org.junit.jupiter.api.function.Executable e) {
        ITParseException x = assertThrows(ITParseException.class, e);
        assertEquals(slug, x.getMessage());
    }

    @Test
    public void testCreateKey() {
        Device d = Device.newDevice("user");
        assertTrue(d.hasDataEncryptionKey(), "new device gets a key");
        assertEquals(Device.DATA_KEY_SIZE, d.getDataEncryptionKey().length);
        byte[] key = d.getDataEncryptionKey().clone();
        assertFalse(d.createKey(), "an existing key is never replaced");
        assertArrayEquals(key, d.getDataEncryptionKey());

        Device empty = new Device();
        assertFalse(empty.hasDataEncryptionKey());
        assertTrue(empty.createKey());
        assertTrue(empty.hasDataEncryptionKey());
        assertNotEquals(java.util.Arrays.toString(key), java.util.Arrays.toString(empty.getDataEncryptionKey()), "random keys");
    }

    @Test
    public void testRoundTrips() throws Exception {
        Device d = Device.newDevice("user");
        for ( String v : new String[]{"hello", "", "a longer value with accents éàü and symbols !@#", "x".repeat(100)} ) {
            String e = d.encrypt(v, SERVER_KEY);
            // An empty string has no block to encrypt, it stays empty
            if ( !v.isEmpty() ) assertNotEquals(v, e);
            assertEquals(v, d.decryptString(e, SERVER_KEY));
        }
        for ( int v : new int[]{0, 1, -1, 42, Integer.MAX_VALUE, Integer.MIN_VALUE} ) {
            assertEquals(v, d.decryptInt(d.encrypt(v, SERVER_KEY), SERVER_KEY));
        }
        for ( double v : new double[]{0.0, -0.5, 21.375, 1e-300, Double.MAX_VALUE, Double.NaN, Double.NEGATIVE_INFINITY} ) {
            assertEquals(Double.valueOf(v), Double.valueOf(d.decryptDouble(d.encrypt(v, SERVER_KEY), SERVER_KEY)));
        }
    }

    @Test
    public void testKeyIsolation() throws Exception {
        Device d1 = Device.newDevice("user");
        Device d2 = Device.newDevice("user");
        String e1 = d1.encrypt("secret-value", SERVER_KEY);
        assertNotEquals(e1, d2.encrypt("secret-value", SERVER_KEY), "device key is part of the key");
        assertNotEquals(e1, d1.encrypt("secret-value", OTHER_SERVER_KEY), "server key is part of the key");

        // Wrong device or server key never gives back the clear value
        String wrong;
        try { wrong = d2.decryptString(e1, SERVER_KEY); } catch (ITParseException x) { wrong = null; }
        assertNotEquals("secret-value", wrong);
        try { wrong = d1.decryptString(e1, OTHER_SERVER_KEY); } catch (ITParseException x) { wrong = null; }
        assertNotEquals("secret-value", wrong);
        assertThrows(ITParseException.class, () -> d2.decryptInt(d1.encrypt(1234, SERVER_KEY), SERVER_KEY));
    }

    @Test
    public void testErrors() {
        Device d = Device.newDevice("user");
        assertSlug("dev-encryption-srvkey-invalid", () -> d.encrypt("v", null));
        assertSlug("dev-encryption-srvkey-invalid", () -> d.encrypt("v", "abcd"));
        assertSlug("dev-encryption-null-value", () -> d.encrypt(null, SERVER_KEY));
        assertSlug("dev-encryption-null-value", () -> d.decryptString(null, SERVER_KEY));
        assertSlug("dev-decryption-failed", () -> d.decryptString("not base64 !!", SERVER_KEY));
        assertSlug("dev-encryption-key-not-set", () -> new Device().encrypt("v", SERVER_KEY));
    }

    @Test
    public void testKeyNotExposed() throws Exception {
        Device d = Device.newDevice("user");
        Device c = d.clone();
        assertArrayEquals(d.getDataEncryptionKey(), c.getDataEncryptionKey(), "clone keeps the key");
        assertNotSame(d.getDataEncryptionKey(), c.getDataEncryptionKey(), "clone does not share the array");

        // Never serialized in JSON
        Field f = Device.class.getDeclaredField("dataEncryptionKey");
        assertNotNull(f.getAnnotation(com.fasterxml.jackson.annotation.JsonIgnore.class));
        String json = new ObjectMapper().writeValueAsString(d);
        assertFalse(json.contains("dataEncryptionKey"), "key not in JSON");
        assertFalse(json.contains("hasDataEncryptionKey"));

        // Not copied in the history
        DeviceHistory h = DeviceHistory.getDeviceHistory(d, DeviceHistoryReason.NO_REASON);
        assertNull(h.getDataEncryptionKey());
    }
}
