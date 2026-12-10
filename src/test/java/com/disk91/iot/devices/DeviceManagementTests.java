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
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.devices.api.interfaces.DeviceHistoryEntryResponseItf;
import com.disk91.devices.api.interfaces.DeviceListElementResponseItf;
import com.disk91.devices.api.interfaces.DeviceResponseItf;
import com.disk91.devices.interfaces.DeviceFilter;
import com.disk91.devices.interfaces.DeviceRole;
import com.disk91.devices.interfaces.DeviceSort;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceHistory;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.sub.DevLocation;
import com.disk91.devices.mdb.repositories.DevicesRepositoryCustomImpl;
import com.disk91.devices.services.DeviceAccessService;
import com.disk91.devices.services.DeviceManagementService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

public class DeviceManagementTests {

    private static final String SERVER_KEY = "d5b504d560363cfe33890c4f5343f387";

    private static DevAttribute attr(String type, String... kv) {
        DevAttribute a = new DevAttribute();
        a.setType(type);
        ArrayList<KeyValues> params = new ArrayList<>();
        for ( int i = 0 ; i < kv.length ; i += 2 ) {
            KeyValues k = new KeyValues();
            k.setKey(kv[i]);
            k.setValues(new ArrayList<>(List.of(kv[i + 1])));
            params.add(k);
        }
        a.setParams(params);
        return a;
    }

    private static String value(List<DevAttribute> attrs, String key) {
        for ( DevAttribute a : attrs ) {
            for ( KeyValues kv : a.getParams() ) {
                if ( kv.getKey().equals(key) ) return kv.getValues().getFirst();
            }
        }
        return null;
    }

    private static List<DevAttribute> sample() {
        return List.of(attr("site", "building", "A", "clear_room", "R12", "hide_code", "1234", "chide_badge", "B99"));
    }

    @Test
    public void testAttributesStoredInClearWhenNotEncrypted() throws ITParseException {
        Device d = Device.newDevice("user");
        d.setClearAttributes(sample(), SERVER_KEY);
        assertEquals("A", value(d.getAttributes(), "building"), "clear storage without encryption");
        assertEquals("1234", value(d.getAttributes(), "hide_code"));
        List<DevAttribute> read = d.getClearAttributes(SERVER_KEY, false);
        assertEquals("A", value(read, "building"));
    }

    @Test
    public void testAttributesEncryptedWithPrefix() throws ITParseException {
        Device d = Device.newDevice("user");
        d.setDataEncrypted(true);
        d.setClearAttributes(sample(), SERVER_KEY);
        assertTrue(value(d.getAttributes(), "building").startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX), "encrypted value prefixed");
        assertTrue(value(d.getAttributes(), "hide_code").startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX));
        assertEquals("R12", value(d.getAttributes(), "clear_room"), "clear_ keys never encrypted");
        assertEquals("B99", value(d.getAttributes(), "chide_badge"), "chide_ keys never encrypted");

        List<DevAttribute> read = d.getClearAttributes(SERVER_KEY, false);
        assertEquals("A", value(read, "building"));
        assertEquals("1234", value(read, "hide_code"));
        assertEquals("R12", value(read, "clear_room"));

        // The stored structure is not modified by the read
        assertTrue(value(d.getAttributes(), "building").startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX));
    }

    @Test
    public void testHiddenAttributesObfuscated() throws ITParseException {
        Device d = Device.newDevice("user");
        d.setDataEncrypted(true);
        d.setClearAttributes(sample(), SERVER_KEY);
        List<DevAttribute> read = d.getClearAttributes(SERVER_KEY, true);
        assertEquals(Device.HIDDEN_ATTRIBUTE_VALUE, value(read, "hide_code"));
        assertEquals(Device.HIDDEN_ATTRIBUTE_VALUE, value(read, "chide_badge"));
        assertEquals("A", value(read, "building"));
        assertEquals("R12", value(read, "clear_room"));
        assertTrue(Device.isHiddenAttributeKey("hide_x") && Device.isHiddenAttributeKey("chide_x") && !Device.isHiddenAttributeKey("clear_x"));
        assertTrue(Device.isClearAttributeKey("clear_x") && Device.isClearAttributeKey("chide_x") && !Device.isClearAttributeKey("hide_x"));
    }

    @Test
    public void testReadDoesNotDependOnCurrentState() throws ITParseException {
        // A value encrypted then the flag changed without conversion stays readable thanks to the prefix
        Device d = Device.newDevice("user");
        d.setDataEncrypted(true);
        d.setClearAttributes(sample(), SERVER_KEY);
        d.setDataEncrypted(false);
        assertEquals("A", value(d.getClearAttributes(SERVER_KEY, false), "building"));
    }

    @Test
    public void testEncryptedWithoutKeyStoredInClear() throws ITParseException {
        Device d = new Device();
        d.setDataEncrypted(true);
        d.setClearAttributes(sample(), SERVER_KEY);
        assertEquals("A", value(d.getAttributes(), "building"), "no device key, clear storage");
        d = Device.newDevice("user");
        d.setDataEncrypted(true);
        d.setClearAttributes(sample(), "");
        assertEquals("A", value(d.getAttributes(), "building"), "no server key, clear storage");
    }

    @Test
    public void testSwitchEncryptionConvertsStructure() throws ITParseException {
        Device d = Device.newDevice("user");
        d.setClearAttributes(sample(), SERVER_KEY);
        assertTrue(d.updateLocation(48.8566, 2.3522, 35.0, 10.0, 1_000_000L, SERVER_KEY));
        assertFalse(d.getLocation().getHexLocation().startsWith(Device.ENCRYPTED_LOCATION_PREFIX));

        // Enable
        assertTrue(d.switchDataEncryption(true, SERVER_KEY));
        assertTrue(d.isDataEncrypted());
        assertTrue(value(d.getAttributes(), "building").startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX), "attributes encrypted");
        assertTrue(d.getLocation().getHexLocation().startsWith(Device.ENCRYPTED_LOCATION_PREFIX), "location encrypted");
        assertEquals(0.0, d.getLocation().getLatitude(), "coordinates not stored");
        DevLocation l = d.getLocation(SERVER_KEY);
        assertEquals(48.8566, l.getLatitude(), 0.0001);
        assertEquals(2.3522, l.getLongitude(), 0.0001);
        assertEquals(1_000_000L, l.getLocationMs(), "location date kept");
        assertEquals("A", value(d.getClearAttributes(SERVER_KEY, false), "building"));
        assertFalse(d.switchDataEncryption(true, SERVER_KEY), "no change");

        // Disable
        assertTrue(d.switchDataEncryption(false, SERVER_KEY));
        assertFalse(d.isDataEncrypted());
        assertEquals("A", value(d.getAttributes(), "building"), "attributes decrypted");
        assertFalse(d.getLocation().getHexLocation().startsWith(Device.ENCRYPTED_LOCATION_PREFIX), "location decrypted");
        assertEquals(48.8566, d.getLocation().getLatitude(), 0.0001);
    }

    @Test
    public void testSwitchEncryptionWithoutServerKey() throws ITParseException {
        Device d = Device.newDevice("user");
        d.setClearAttributes(sample(), SERVER_KEY);
        ITParseException x = assertThrows(ITParseException.class, () -> d.switchDataEncryption(true, ""));
        assertEquals("dev-encryption-srvkey-invalid", x.getMessage());
        assertFalse(d.isDataEncrypted(), "unchanged");
        assertEquals("A", value(d.getAttributes(), "building"));
    }

    @Test
    public void testSwitchEncryptionCreatesMissingKey() throws ITParseException {
        Device d = new Device();
        d.setClearAttributes(sample(), SERVER_KEY);
        assertFalse(d.hasDataEncryptionKey());
        assertTrue(d.switchDataEncryption(true, SERVER_KEY));
        assertTrue(d.hasDataEncryptionKey(), "key created on enable");
        assertTrue(value(d.getAttributes(), "building").startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX));
    }

    @Test
    public void testLocationContextEncryption() throws ITParseException {
        // Clear device: floor and referential stored as is
        Device d = Device.newDevice("user");
        d.setLocationContext("2", "Building A", SERVER_KEY);
        assertEquals("2", d.getLocation().getFloor());
        assertEquals("Building A", d.getLocation().getReferential());

        // Encrypted device: prefixed encrypted values, decrypted by getLocation, empty stays empty
        d.setDataEncrypted(true);
        d.setLocationContext("2", "Building A", SERVER_KEY);
        assertTrue(d.getLocation().getFloor().startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX));
        assertTrue(d.getLocation().getReferential().startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX));
        assertFalse(d.getLocation().getReferential().contains("Building"));
        DevLocation l = d.getLocation(SERVER_KEY);
        assertEquals("2", l.getFloor());
        assertEquals("Building A", l.getReferential());
        d.setLocationContext("", null, SERVER_KEY);
        assertEquals("", d.getLocation().getFloor());
        assertEquals("", d.getLocation().getReferential());

        // A wrong key can't read the referential (AES/CBC/NoPadding: garbage, not an error, as for the attributes)
        d.setLocationContext("2", "Building A", SERVER_KEY);
        String wrong;
        try {
            wrong = d.getLocation("00112233445566778899aabbccddeeff").getReferential();
        } catch (ITParseException x) {
            wrong = null;
        }
        assertNotEquals("Building A", wrong);
    }

    @Test
    public void testSwitchEncryptionConvertsLocationContext() throws ITParseException {
        Device d = Device.newDevice("user");
        assertTrue(d.updateLocation(48.8566, 2.3522, 35.0, 10.0, 1_000_000L, SERVER_KEY));
        d.setLocationContext("B1", "Site Nord", SERVER_KEY);
        assertTrue(d.switchDataEncryption(true, SERVER_KEY));
        assertTrue(d.getLocation().getFloor().startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX), "floor encrypted");
        assertTrue(d.getLocation().getReferential().startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX), "referential encrypted");
        assertEquals(35.0, d.getLocation().getAltitude(), 0.001, "altitude in clear");
        assertEquals(10, d.getLocation().getAccuracy(), "accuracy in clear");
        DevLocation l = d.getLocation(SERVER_KEY);
        assertEquals("B1", l.getFloor());
        assertEquals("Site Nord", l.getReferential());

        assertTrue(d.switchDataEncryption(false, SERVER_KEY));
        assertEquals("B1", d.getLocation().getFloor(), "floor decrypted");
        assertEquals("Site Nord", d.getLocation().getReferential(), "referential decrypted");

        // Without coordinates the context is converted too
        Device n = Device.newDevice("user");
        n.setLocationContext("3", "Tower", SERVER_KEY);
        assertTrue(n.switchDataEncryption(true, SERVER_KEY));
        assertTrue(n.getLocation().getReferential().startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX));
        assertEquals("Tower", n.getLocation(SERVER_KEY).getReferential());
    }

    // Expose the criteria builder of the repository
    static class CriteriaProbe extends DevicesRepositoryCustomImpl {
        String criteria(DeviceFilter f) {
            return buildCriteria(f).getCriteriaObject().toString();
        }
    }

    @Test
    public void testHiddenStatesFilter() {
        assertEquals(EnumSet.of(DeviceState.LOST, DeviceState.TRASHED, DeviceState.DELETED), DeviceState.HIDDEN_BY_DEFAULT);
        assertTrue(DeviceState.TRASHED.isHiddenByDefault());
        assertFalse(DeviceState.RECYCLED.isHiddenByDefault());

        CriteriaProbe p = new CriteriaProbe();
        Set<String> g = Set.of("grp1");
        // Default view: hidden states excluded
        String def = p.criteria(new DeviceFilter(false, g, null, null, null, null, null, null, false));
        assertTrue(def.contains("$nin") && def.contains("LOST") && def.contains("TRASHED") && def.contains("DELETED"), def);
        // All states: no state restriction
        String all = p.criteria(new DeviceFilter(false, g, null, null, null, null, List.of(), null, true));
        assertFalse(all.contains("devState"), all);
        // Explicit states win, even hidden ones, without exclusion
        String exp = p.criteria(new DeviceFilter(false, g, null, null, null, null, List.of(DeviceState.LOST, DeviceState.OPEN), null, false));
        assertTrue(exp.contains("$in") && exp.contains("LOST") && !exp.contains("$nin"), exp);
    }

    @Test
    public void testHistoryEntry() {
        Device d = Device.newDevice("user");
        d.setUpdatedBy("user-login");
        DeviceHistory h = DeviceHistory.getDeviceHistory(d, DeviceHistoryReason.DEVICE_GROUP_CHANGE);
        DeviceHistoryEntryResponseItf e = DeviceHistoryEntryResponseItf.build(h, "user-login");
        assertEquals("user-login", e.getUpdatedBy());
        assertEquals(DeviceHistoryReason.DEVICE_GROUP_CHANGE, e.getReason());
        assertTrue(e.isSelf());
        assertFalse(e.isSystem());
        assertTrue(e.getDateMs() > 0);
        assertFalse(DeviceHistoryEntryResponseItf.build(h, "other-login").isSelf());

        // Automatic update
        d.setUpdatedBy(Device.SYSTEM_UPDATER_PREFIX + "chirpstack-v4");
        e = DeviceHistoryEntryResponseItf.build(DeviceHistory.getDeviceHistory(d, DeviceHistoryReason.DEVICE_UPDATE), "user-login");
        assertTrue(e.isSystem());
        assertFalse(e.isSelf());

        // Missing values
        DeviceHistory empty = new DeviceHistory();
        e = DeviceHistoryEntryResponseItf.build(empty, "user-login");
        assertEquals("", e.getUpdatedBy());
        assertEquals(DeviceHistoryReason.NO_REASON, e.getReason());
        assertFalse(e.isSelf());

        // Only who / when / why are exposed
        Set<String> fields = new java.util.HashSet<>();
        for ( java.lang.reflect.Field f : DeviceHistoryEntryResponseItf.class.getDeclaredFields() ) {
            if ( !java.lang.reflect.Modifier.isStatic(f.getModifiers()) ) fields.add(f.getName());
        }
        assertEquals(Set.of("dateMs", "updatedBy", "self", "system", "reason"), fields);
    }

    @Test
    public void testSortParsing() {
        assertEquals(new DeviceSort.Order(DeviceSort.NAME, true), DeviceSort.Order.parse(null, null));
        assertEquals(new DeviceSort.Order(DeviceSort.LAST_SEEN, false), DeviceSort.Order.parse("lastSeen", ""), "most recent first by default");
        assertEquals(new DeviceSort.Order(DeviceSort.LAST_SEEN, true), DeviceSort.Order.parse("lastSeen", "ASC"));
        assertEquals(new DeviceSort.Order(DeviceSort.BATTERY_LEVEL, true), DeviceSort.Order.parse("batteryLevel", null));
        assertEquals(new DeviceSort.Order(DeviceSort.FIRMWARE_VERSION, false), DeviceSort.Order.parse(" firmwareVersion ", "desc"));
        assertNull(DeviceSort.Order.parse("battery", null), "unknown sort");
        assertNull(DeviceSort.Order.parse("name", "up"), "unknown order");
        assertNull(DeviceSort.fromApiName("{\"$gt\":1}"));
        assertEquals("lastSeenDateMs", DeviceSort.LAST_SEEN.getField());
    }

    @Test
    public void testListElementJson() throws Exception {
        String json = new ObjectMapper().writeValueAsString(new DeviceListElementResponseItf());
        assertTrue(json.contains("\"communicationIds\":[]"), json);
        assertTrue(json.contains("\"location\":"), json);
        assertTrue(json.contains("\"firmwareVersion\":"), json);
        assertFalse(json.contains("dataEncryptionKey"), json);
    }

    // Expose the group id verification of the service
    static class GroupIdProbe extends DeviceManagementService {
        void verify(String groupId) throws ITParseException {
            checkGroupId(groupId);
        }
    }

    @Test
    public void testGroupIdFormat() throws ITParseException {
        GroupIdProbe p = new GroupIdProbe();
        p.verify("JHSLJKZHDJZL");
        // Virtual group of a user: user_ + SHA-256 login (69 characters)
        p.verify("user_" + "3C31BC287CAB57C2179760A1B2C3D4E5F60718293A4B5C6D7E8F901234567890".substring(0, 64));
        p.verify("user_" + "a".repeat(64));
        assertThrows(ITParseException.class, () -> p.verify(null));
        assertThrows(ITParseException.class, () -> p.verify("A".repeat(65)), "standard group too long");
        assertThrows(ITParseException.class, () -> p.verify("user_" + "g".repeat(64)), "not a login");
        assertThrows(ITParseException.class, () -> p.verify("user_" + "a".repeat(65)));
        assertThrows(ITParseException.class, () -> p.verify("{\"$ne\":1}"));
    }

    @Test
    public void testPublicId() {
        Device d = Device.newDevice("user");
        String a = d.generatePublicId();
        assertTrue(a.matches("^[0-9a-f]{16}$"), "8 bytes in hex");
        assertEquals(a, d.getPublicId());
        assertNotEquals(a, d.generatePublicId(), "random, previous revoked");
    }

    @Test
    public void testDeviceRoles() {
        assertEquals(DeviceRole.READ, DeviceRole.fromRoleName("ROLE_DEVICE_READ"));
        assertEquals(DeviceRole.ADMIN, DeviceRole.fromRoleName("ROLE_DEVICE_ADMIN"));
        assertNull(DeviceRole.fromRoleName("ROLE_GROUP_ADMIN"));
        assertNull(DeviceRole.fromRoleName(null));
    }

    @Test
    public void testDeletedState() {
        assertEquals(DeviceState.DELETED, DeviceState.valueOf("DELETED"));
    }

    @Test
    public void testResponseNeverExposesSecrets() throws Exception {
        String json = new ObjectMapper().writeValueAsString(new DeviceResponseItf());
        assertFalse(json.contains("dataEncryptionKey"), "device key never returned");
        assertFalse(json.contains("billingPeriod"), "billing periods never returned");
        assertFalse(json.contains("lastMetadataVerificationMs"), "metadata verification never returned");
        assertTrue(json.contains("\"roles\""));
    }

    @Test
    public void testResponseJsonLocationAndCommunicationIds() throws Exception {
        Device d = Device.newDevice("user");
        assertTrue(d.updateLocation(48.8566, 2.3522, 35.0, 10.0, 1_000_000L, SERVER_KEY));
        DeviceResponseItf r = new DeviceResponseItf();
        r.setLocation(d.getLocation(SERVER_KEY));
        DevAttribute com = new DevAttribute();
        com.setType("lorawan");
        KeyValues kv = new KeyValues();
        kv.setOnKeyValue("deveui", "70B3D57ED0001234");
        com.setParams(new ArrayList<>(List.of(kv)));
        r.setCommunicationIds(new ArrayList<>(List.of(com)));
        String json = new ObjectMapper().writeValueAsString(r);
        assertTrue(json.contains("\"location\":{"), json);
        assertTrue(json.contains("\"latitude\":48.8566"), json);
        assertTrue(json.contains("\"communicationIds\":[{"), json);
        assertTrue(json.contains("70B3D57ED0001234"), json);
    }

    // ==========================================================================
    // i18n

    private static final String MODULE_I18N = "doc/modules/devices/i18n.md";
    private static final String SKILL_DIR = "doc/modules/devices/skills/skill_device_management/";

    private static String deviceSection() throws Exception {
        String[] parts = Files.readString(Path.of(MODULE_I18N)).split("\n### Device management\n");
        assertEquals(2, parts.length, "device management section must exist once");
        return parts[1];
    }

    @Test
    public void testDeviceSlugsTranslated() throws Exception {
        String section = deviceSection();
        ArrayList<String> missing = new ArrayList<>();
        // Every slug of the device management service and API
        for ( String f : List.of(
                "src/main/java/com/disk91/devices/services/DeviceManagementService.java",
                "src/main/java/com/disk91/devices/api/ApiDevice.java") ) {
            Matcher m = Pattern.compile("\"(dev-device-[a-z0-9-]*[a-z0-9])\"").matcher(Files.readString(Path.of(f)));
            while ( m.find() ) {
                if ( !section.contains("\"" + m.group(1) + "\":") ) missing.add(m.group(1));
            }
        }
        // Family validators reused with a device slug
        Matcher m = Pattern.compile("\"dev-family-((attr|bat|timezone)-[a-z0-9-]+)\"")
                .matcher(Files.readString(Path.of("src/main/java/com/disk91/devices/services/DeviceFamilyService.java")));
        while ( m.find() ) {
            String d = "dev-device-" + m.group(1);
            if ( !section.contains("\"" + d + "\":") ) missing.add(d);
            if ( m.group(2).equals("attr") ) {
                String c = "dev-device-comid-" + m.group(1).substring("attr-".length());
                if ( !section.contains("\"" + c + "\":") ) missing.add(c);
            }
        }
        // Lifecycle, sub-states and roles labels
        for ( DeviceState st : DeviceState.values() ) {
            String k = "dev-state-" + st.name().toLowerCase();
            if ( !section.contains("\"" + k + "\":") ) missing.add(k);
            if ( !section.contains("\"" + k + "-note\":") ) missing.add(k + "-note");
        }
        for ( DeviceRole r : DeviceRole.values() ) {
            String k = "dev-role-" + r.name().toLowerCase();
            if ( !section.contains("\"" + k + "\":") ) missing.add(k);
        }
        assertTrue(missing.isEmpty(), "missing i18n entries: " + missing);
    }

    @Test
    public void testSkillI18nSync() throws Exception {
        String section = deviceSection();
        String skill = Files.readString(Path.of(SKILL_DIR + "assets/i18n.md"));
        String code = Files.readString(Path.of(SKILL_DIR + "assets/device_management.md"));
        String doc = Files.readString(Path.of(SKILL_DIR + "SKILL.md"));
        ArrayList<String> missing = new ArrayList<>();
        Matcher m = Pattern.compile("^\"([a-z0-9_-]+)\":", Pattern.MULTILINE).matcher(section);
        int count = 0;
        while ( m.find() ) {
            count++;
            if ( !skill.contains("\"" + m.group(1) + "\":") ) missing.add(m.group(1));
        }
        // Family and encryption errors returned by the device update
        for ( String k : List.of("dev-family-assign-forbidden", "dev-family-invalid-id", "dev-family-not-found",
                "dev-family-user-not-found", "dev-encryption-srvkey-invalid", "dev-encryption-failed", "dev-decryption-failed") ) {
            if ( !skill.contains("\"" + k + "\":") ) missing.add(k);
        }
        // Address search errors of the common module, the skill and the common module must stay in sync
        String common = Files.readString(Path.of("doc/modules/common/i18n.md"));
        Matcher cm = Pattern.compile("\"(common-geoc-[a-z0-9-]*[a-z0-9])\"")
                .matcher(Files.readString(Path.of("src/main/java/com/disk91/common/services/GoogleAddressGeocodingService.java")));
        while ( cm.find() ) {
            String k = cm.group(1);
            if ( !common.contains("\"" + k + "\":") ) missing.add("common:" + k);
            if ( !skill.contains("\"" + k + "\":") ) missing.add(k);
        }
        // UI keys used in the skill code examples and documentation
        for ( String src : List.of(code, doc) ) {
            m = Pattern.compile("'(dev-[a-z0-9_-]+-ui-[a-z0-9_-]*[a-z0-9_])'").matcher(src);
            while ( m.find() ) {
                if ( !skill.contains("\"" + m.group(1) + "\":") ) missing.add(m.group(1));
            }
        }
        assertTrue(count > 100, "device management i18n keys not found");
        assertTrue(missing.isEmpty(), "missing skill i18n entries: " + missing);
    }
}
