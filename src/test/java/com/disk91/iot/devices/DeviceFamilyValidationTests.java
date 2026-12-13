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

import com.disk91.common.tools.exceptions.ITHackerException;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.devices.api.interfaces.DeviceFamilyAggregationResponseItf;
import com.disk91.devices.api.interfaces.DeviceFamilyCreateBody;
import com.disk91.devices.api.interfaces.DeviceFamilyUnitCategoryResponseItf;
import com.disk91.devices.api.interfaces.DeviceFamilyUnitResponseItf;
import com.disk91.devices.config.DevicesConfig;
import com.disk91.devices.interfaces.*;
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DevFamilyHierarchy;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.api.interfaces.DeviceFamilyUpdateBody;
import com.disk91.common.interfaces.KeyValues;
import com.disk91.devices.services.DeviceFamilyCache;
import com.disk91.devices.services.DeviceFamilyService;
import com.disk91.groups.tools.GroupsHierarchySimplified;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UserGroupRolesService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests of the device family enums JSON mapping and of the input validation rules.
 * No database or Spring context required.
 */
@ExtendWith(MockitoExtension.class)
public class DeviceFamilyValidationTests {

    private final ObjectMapper mapper = new ObjectMapper();

    @Mock
    private DevicesConfig devicesConfig;

    @Mock
    private UserGroupRolesService userGroupRolesService;

    @Mock
    private UserCommon userCommon;

    @Mock
    private DeviceFamilyCache deviceFamilyCache;

    @InjectMocks
    private DeviceFamilyService deviceFamilyService;

    @BeforeEach
    public void setup() {
        lenient().when(devicesConfig.getDevicesFamilyNameMaxLength()).thenReturn(100);
        lenient().when(devicesConfig.getDevicesFamilyDescriptionMaxLength()).thenReturn(2000);
        lenient().when(devicesConfig.getDevicesFamilyIconMaxLength()).thenReturn(64);
        lenient().when(devicesConfig.getDevicesFamilyFieldsMax()).thenReturn(5);
        lenient().when(devicesConfig.getDevicesFamilyFieldNameMaxLength()).thenReturn(64);
        lenient().when(devicesConfig.getDevicesFamilyFieldDescriptionMaxLength()).thenReturn(500);
        lenient().when(devicesConfig.getDevicesFamilyTagsMax()).thenReturn(3);
        lenient().when(devicesConfig.getDevicesFamilyTagMaxLength()).thenReturn(32);
        lenient().when(devicesConfig.getDevicesFamilyHierarchyMaxLength()).thenReturn(64);
        lenient().when(devicesConfig.getDevicesFamilyHierarchyTypesMax()).thenReturn(3);
        lenient().when(devicesConfig.getDevicesFamilyAttributesMax()).thenReturn(3);
        lenient().when(devicesConfig.getDevicesFamilyAttributeParamsMax()).thenReturn(2);
        lenient().when(devicesConfig.getDevicesFamilyAttributeValuesMax()).thenReturn(2);
        lenient().when(devicesConfig.getDevicesFamilyAttributeValueMaxLength()).thenReturn(16);
    }

    private DevFamilyField field(String name, DeviceFamilyFieldType type, DeviceFamilyAggregation aggregation) {
        DevFamilyField f = new DevFamilyField();
        f.setName(name);
        f.setType(type);
        f.setAggregation(aggregation);
        return f;
    }

    // ==========================================================================
    // Enums JSON mapping

    @Test
    public void testUnitJsonMapping() throws Exception {
        assertEquals(DeviceFamilyFieldUnit.PERCENT_RH, mapper.readValue("\"%RH\"", DeviceFamilyFieldUnit.class));
        assertEquals(DeviceFamilyFieldUnit.GAL_US_PER_MIN, mapper.readValue("\"gal US/min\"", DeviceFamilyFieldUnit.class));
        assertEquals("\"%RH\"", mapper.writeValueAsString(DeviceFamilyFieldUnit.PERCENT_RH));

        // Units are case-sensitive: megabit vs megabyte
        assertEquals(DeviceFamilyFieldUnit.MBIT, DeviceFamilyFieldUnit.fromValue("mb"));
        assertEquals(DeviceFamilyFieldUnit.MBYTE, DeviceFamilyFieldUnit.fromValue("MB"));
        assertEquals(DeviceFamilyFieldUnit.UNKNOWN, DeviceFamilyFieldUnit.fromValue("Mb"));
        assertEquals(DeviceFamilyFieldUnit.UNKNOWN, mapper.readValue("\"furlong\"", DeviceFamilyFieldUnit.class));

        // Every unit value is unique so the mapping is reversible
        for ( DeviceFamilyFieldUnit u : DeviceFamilyFieldUnit.values() ) {
            assertEquals(u, DeviceFamilyFieldUnit.fromValue(u.getValue()));
        }
    }

    @Test
    public void testOtherEnumsJsonMapping() throws Exception {
        assertEquals(DeviceFamilyScope.PUBLIC, mapper.readValue("\"Public\"", DeviceFamilyScope.class));
        assertEquals(DeviceFamilyScope.UNKNOWN, mapper.readValue("\"everybody\"", DeviceFamilyScope.class));
        assertEquals("\"shared\"", mapper.writeValueAsString(DeviceFamilyScope.SHARED));
        assertEquals(DeviceFamilyAggregation.AVG_MIN_MAX, mapper.readValue("\"avg_min_max\"", DeviceFamilyAggregation.class));
        assertEquals(DeviceFamilyFieldType.DOUBLE, mapper.readValue("\"double\"", DeviceFamilyFieldType.class));
        assertEquals(DeviceFamilyDecoderType.YAML_STD, mapper.readValue("\"yaml_std\"", DeviceFamilyDecoderType.class));
    }

    @Test
    public void testBodyDeserialization() throws Exception {
        String json = """
                {
                  "scope": "personal",
                  "name": "EM300",
                  "dataStruct": [
                    { "name": "temp", "type": "double", "isArray": true, "unit": "celsius",
                      "isMandatory": true, "aggregation": "last" }
                  ],
                  "decoder": { "type": "object" },
                  "hierarchy": { "vendor": "Milesight", "type": ["temperature"], "model": "EM300", "version": "v1" }
                }
                """;
        DeviceFamilyCreateBody b = mapper.readValue(json, DeviceFamilyCreateBody.class);
        assertEquals(DeviceFamilyScope.PERSONAL, b.getScope());
        DevFamilyField f = b.getDataStruct().getFirst();
        assertTrue(f.getIsArray());
        assertTrue(f.getIsMandatory());
        assertEquals(DeviceFamilyFieldUnit.CELSIUS, f.getUnit());
        assertEquals(DeviceFamilyAggregation.LAST, f.getAggregation());
        assertEquals(DeviceFamilyDecoderType.OBJECT, b.getDecoder().getType());

        // Serialized field keeps the documented property names
        String out = mapper.writeValueAsString(f);
        assertTrue(out.contains("\"isArray\":true"));
        assertTrue(out.contains("\"isMandatory\":true"));
        assertTrue(out.contains("\"unit\":\"celsius\""));
    }

    // ==========================================================================
    // Data structure validation

    @Test
    public void testDataStructDefaultsAndNormalization() throws Exception {
        ArrayList<DevFamilyField> r = deviceFamilyService.validateDataStruct(List.of(
                field(" battery ", DeviceFamilyFieldType.INTEGER, null)
        ), "test");
        assertEquals(1, r.size());
        assertEquals("battery", r.getFirst().getName());
        assertEquals(DeviceFamilyFieldUnit.NONE, r.getFirst().getUnit());
        assertEquals(DeviceFamilyAggregation.NONE, r.getFirst().getAggregation());
        assertEquals("", r.getFirst().getDescription());
        assertTrue(deviceFamilyService.validateDataStruct(null, "test").isEmpty());
    }

    @Test
    public void testDataStructRejections() {
        assertSlug("dev-family-field-name-dup", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                field("a", DeviceFamilyFieldType.DOUBLE, null), field("a", DeviceFamilyFieldType.DOUBLE, null)), "test"));
        assertSlug("dev-family-field-name-invalid", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                field("a.b", DeviceFamilyFieldType.DOUBLE, null)), "test"));
        assertSlug("dev-family-field-name-required", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                field("", DeviceFamilyFieldType.DOUBLE, null)), "test"));
        assertSlug("dev-family-field-type-invalid", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                field("a", DeviceFamilyFieldType.UNKNOWN, null)), "test"));
        assertSlug("dev-family-field-aggr-invalid", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                field("a", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.UNKNOWN)), "test"));
        assertSlug("dev-family-field-aggr-type", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                field("a", DeviceFamilyFieldType.BOOLEAN, DeviceFamilyAggregation.MAX)), "test"));
        assertSlug("dev-family-too-many-fields", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                field("a", DeviceFamilyFieldType.DOUBLE, null), field("b", DeviceFamilyFieldType.DOUBLE, null),
                field("c", DeviceFamilyFieldType.DOUBLE, null), field("d", DeviceFamilyFieldType.DOUBLE, null),
                field("e", DeviceFamilyFieldType.DOUBLE, null), field("f", DeviceFamilyFieldType.DOUBLE, null)), "test"));

        DevFamilyField array = field("a", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.SUM);
        array.setIsArray(true);
        assertSlug("dev-family-field-aggr-array", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(array), "test"));

        DevFamilyField unit = field("a", DeviceFamilyFieldType.DOUBLE, null);
        unit.setUnit(DeviceFamilyFieldUnit.UNKNOWN);
        assertSlug("dev-family-field-unit-invalid", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(unit), "test"));
    }

    @Test
    public void testFieldEncryption() throws Exception {
        // The flag is kept by the validation, boolean fields can't be encrypted
        DevFamilyField enc = field("secret", DeviceFamilyFieldType.STRING, null);
        enc.setEncrypted(true);
        DevFamilyField num = field("level", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX);
        num.setEncrypted(true);
        List<DevFamilyField> r = deviceFamilyService.validateDataStruct(List.of(enc, num, field("clear", DeviceFamilyFieldType.INTEGER, null)), "test");
        assertTrue(r.get(0).getEncrypted());
        assertTrue(r.get(1).getEncrypted());
        assertFalse(r.get(2).getEncrypted(), "not encrypted by default");
        assertTrue(r.get(0).clone().getEncrypted(), "clone keeps the flag");

        DevFamilyField bool = field("flag", DeviceFamilyFieldType.BOOLEAN, null);
        bool.setEncrypted(true);
        assertSlug("dev-family-field-encrypt-type", ITParseException.class,
                () -> deviceFamilyService.validateDataStruct(List.of(bool), "test"));

        // JSON property name
        DevFamilyField parsed = mapper.readValue("{\"name\":\"x\",\"type\":\"string\",\"encrypted\":true}", DevFamilyField.class);
        assertTrue(parsed.getEncrypted());
        assertTrue(mapper.writeValueAsString(parsed).contains("\"encrypted\":true"));
    }

    private DevFamilyField characteristic(String name, DeviceFamilyFieldType type, DeviceFamilyFieldUnit unit) {
        DevFamilyField f = field(name, type, DeviceFamilyAggregation.LAST);
        f.setUnit(unit);
        f.setIsDeviceCharacteristic(true);
        return f;
    }

    @Test
    public void testCharacteristicFromUnit() {
        assertEquals(DeviceCharacteristic.BATTERY_VOLTAGE, DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.MILLI_VOLT));
        assertEquals(DeviceCharacteristic.BATTERY_VOLTAGE, DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.VOLT));
        assertEquals(DeviceCharacteristic.BATTERY_LEVEL, DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.PERCENT));
        assertEquals(DeviceCharacteristic.LATITUDE, DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.LATITUDE));
        assertEquals(DeviceCharacteristic.LONGITUDE, DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.LONGITUDE));
        assertEquals(DeviceCharacteristic.ALTITUDE, DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.ALTITUDE));
        assertEquals(DeviceCharacteristic.LOCATION_ACCURACY, DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.ACCURACY_METER));
        assertNull(DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.HDOP));
        assertNull(DeviceCharacteristic.fromUnit(DeviceFamilyFieldUnit.CELSIUS));
        assertNull(DeviceCharacteristic.fromUnit(null));
        assertTrue(DeviceCharacteristic.ALTITUDE.isPosition());
        assertFalse(DeviceCharacteristic.BATTERY_LEVEL.isPosition());
    }

    @Test
    public void testDeviceCharacteristic() throws Exception {
        // Battery and position characteristics accepted, flag kept, default false
        List<DevFamilyField> r = deviceFamilyService.validateDataStruct(List.of(
                characteristic("vbat", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.MILLI_VOLT),
                characteristic("bat", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.PERCENT),
                characteristic("lat", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE),
                characteristic("lng", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LONGITUDE),
                field("temp", DeviceFamilyFieldType.DOUBLE, null)), "test");
        assertTrue(r.get(0).getIsDeviceCharacteristic());
        assertTrue(r.get(3).getIsDeviceCharacteristic());
        assertFalse(r.get(4).getIsDeviceCharacteristic(), "not a device characteristic by default");
        assertTrue(r.get(0).clone().getIsDeviceCharacteristic(), "clone keeps the flag");
        assertDoesNotThrow(() -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("lat", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE),
                characteristic("lng", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LONGITUDE),
                characteristic("alt", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.ALTITUDE),
                characteristic("acc", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.ACCURACY_METER)), "test"));
        // A position unit without the flag has no constraint
        assertDoesNotThrow(() -> deviceFamilyService.validateDataStruct(List.of(
                field("x", DeviceFamilyFieldType.DOUBLE, null)), "test"));

        // Family helper
        DeviceFamily fam = new DeviceFamily();
        fam.setDataStruct(new ArrayList<>(r));
        assertEquals(List.of("vbat", "bat", "lat", "lng"), fam.getDeviceCharacteristicFields().stream().map(DevFamilyField::getName).toList());
        fam.setDataStruct(null);
        assertTrue(fam.getDeviceCharacteristicFields().isEmpty());

        // Rejections
        assertSlug("dev-family-field-char-unit", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("b", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.CELSIUS)), "test"));
        assertSlug("dev-family-field-char-unit", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("b", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.HDOP)), "test"));
        assertSlug("dev-family-field-char-unit", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("b", DeviceFamilyFieldType.DOUBLE, null)), "test"));
        assertSlug("dev-family-field-char-type", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("b", DeviceFamilyFieldType.STRING, DeviceFamilyFieldUnit.PERCENT)), "test"));
        DevFamilyField arr = characteristic("b", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.MILLI_VOLT);
        arr.setIsArray(true);
        assertSlug("dev-family-field-char-type", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(arr), "test"));
        DevFamilyField enc = characteristic("b", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.MILLI_VOLT);
        enc.setEncrypted(true);
        assertSlug("dev-family-field-char-crypt", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(enc), "test"));
        assertSlug("dev-family-field-char-dup", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("a", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.MILLI_VOLT),
                characteristic("b", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.VOLT)), "test"));
        assertSlug("dev-family-field-char-dup", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("a", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE),
                characteristic("b", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE),
                characteristic("c", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LONGITUDE)), "test"));
        assertSlug("dev-family-field-char-position", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("a", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE)), "test"));
        assertSlug("dev-family-field-char-position", ITParseException.class, () -> deviceFamilyService.validateDataStruct(List.of(
                characteristic("a", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.ALTITUDE)), "test"));

        // JSON property name
        DevFamilyField parsed = mapper.readValue("{\"name\":\"x\",\"type\":\"integer\",\"unit\":\"mV\",\"isDeviceCharacteristic\":true}", DevFamilyField.class);
        assertTrue(parsed.getIsDeviceCharacteristic());
        assertTrue(mapper.writeValueAsString(parsed).contains("\"isDeviceCharacteristic\":true"));
        assertFalse(mapper.writeValueAsString(parsed).contains("isBattery"));
        assertFalse(mapper.readValue("{\"name\":\"x\",\"type\":\"integer\"}", DevFamilyField.class).getIsDeviceCharacteristic());
    }

    // ==========================================================================
    // Device defaults

    @Test
    public void testBatteryDefaults() throws Exception {
        assertEquals(0, deviceFamilyService.validateBatteryCapacity(0));
        assertEquals(2600, deviceFamilyService.validateBatteryCapacity(2600));
        assertEquals(DeviceFamilyService.BATTERY_CAPACITY_MAX_MAH, deviceFamilyService.validateBatteryCapacity(DeviceFamilyService.BATTERY_CAPACITY_MAX_MAH));
        assertSlug("dev-family-bat-capa-invalid", ITParseException.class, () -> deviceFamilyService.validateBatteryCapacity(-1));
        assertSlug("dev-family-bat-capa-invalid", ITParseException.class, () -> deviceFamilyService.validateBatteryCapacity(DeviceFamilyService.BATTERY_CAPACITY_MAX_MAH + 1));
        assertEquals(3300, deviceFamilyService.validateBatteryLowLevel(3300));
        assertEquals(0, deviceFamilyService.validateBatteryLowLevel(0));
        assertSlug("dev-family-bat-low-invalid", ITParseException.class, () -> deviceFamilyService.validateBatteryLowLevel(-1));
        assertSlug("dev-family-bat-low-invalid", ITParseException.class, () -> deviceFamilyService.validateBatteryLowLevel(Device.BATTERY_MAX_MV + 1));
    }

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

    @Test
    public void testAttributes() throws Exception {
        assertTrue(deviceFamilyService.validateAttributes(null, "test").isEmpty(), "optional");
        List<DevAttribute> r = deviceFamilyService.validateAttributes(List.of(
                attr(" site ", kv(" building ", " B1 ", "B2"), kv("floor", "3")),
                attr("owner.team", kv("name", "ops"))), "test");
        assertEquals(2, r.size());
        assertEquals("site", r.get(0).getType(), "type trimmed");
        assertEquals("building", r.get(0).getParams().get(0).getKey(), "key trimmed");
        assertEquals(List.of("B1", "B2"), r.get(0).getParams().get(0).getValues(), "values trimmed");
        assertEquals("", deviceFamilyService.validateAttributes(List.of(attr("t", kv("k", ""))), "test").get(0).getParams().get(0).getValues().get(0),
                "empty value accepted");

        assertSlug("dev-family-attr-too-many", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(
                attr("a", kv("k", "v")), attr("b", kv("k", "v")), attr("c", kv("k", "v")), attr("d", kv("k", "v"))), "test"));
        assertSlug("dev-family-attr-type-invalid", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("bad type", kv("k", "v"))), "test"));
        assertSlug("dev-family-attr-type-invalid", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr(null, kv("k", "v"))), "test"));
        assertSlug("dev-family-attr-type-dup", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", kv("k", "v")), attr(" a", kv("k", "v"))), "test"));
        assertSlug("dev-family-attr-key-invalid", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a")), "test"));
        assertSlug("dev-family-attr-key-invalid", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", kv("k/x", "v"))), "test"));
        assertSlug("dev-family-attr-key-dup", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", kv("k", "v"), kv("k", "w"))), "test"));
        assertSlug("dev-family-attr-params-many", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", kv("k", "v"), kv("l", "v"), kv("m", "v"))), "test"));
        assertSlug("dev-family-attr-value-invalid", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", kv("k", "v", "w", "x"))), "test"));
        assertSlug("dev-family-attr-value-invalid", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", kv("k", "x".repeat(17)))), "test"));
        KeyValues noValues = new KeyValues();
        noValues.setKey("k");
        assertSlug("dev-family-attr-value-invalid", ITParseException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", noValues)), "test"));
        assertSlug("dev-family-suspicious-input", ITHackerException.class, () -> deviceFamilyService.validateAttributes(List.of(attr("a", kv("k", "<script>"))), "test"));
    }

    @Test
    public void testTimezone() throws Exception {
        assertEquals("UTC", deviceFamilyService.validateTimezone(null));
        assertEquals("UTC", deviceFamilyService.validateTimezone("  "));
        assertEquals("UTC", deviceFamilyService.validateTimezone("UTC"));
        assertEquals("Europe/Paris", deviceFamilyService.validateTimezone(" Europe/Paris "));
        assertEquals("America/New_York", deviceFamilyService.validateTimezone("America/New_York"));
        assertSlug("dev-family-timezone-invalid", ITParseException.class, () -> deviceFamilyService.validateTimezone("+02:00"));
        assertSlug("dev-family-timezone-invalid", ITParseException.class, () -> deviceFamilyService.validateTimezone("Mars/Olympus"));
        assertSlug("dev-family-timezone-invalid", ITParseException.class, () -> deviceFamilyService.validateTimezone("europe/paris"));
        assertSlug("dev-family-timezone-invalid", ITParseException.class, () -> deviceFamilyService.validateTimezone("x".repeat(65)));

        // Defaults, old documents and JSON
        assertEquals("UTC", DeviceFamily.newDeviceFamily("u", DeviceFamilyScope.PERSONAL, 1).getTimezone());
        assertEquals("UTC", new DeviceFamily().getTimezone());
        DeviceFamily f = DeviceFamily.newDeviceFamily("u", DeviceFamilyScope.PERSONAL, 1);
        f.setTimezone("Europe/Paris");
        assertEquals("Europe/Paris", f.clone().getTimezone());
        assertEquals("Asia/Tokyo", mapper.readValue("{\"timezone\":\"Asia/Tokyo\"}", DeviceFamilyCreateBody.class).getTimezone());
        assertNull(mapper.readValue("{}", DeviceFamilyUpdateBody.class).getTimezone());
    }

    @Test
    public void testDeviceDefaultsJson() throws Exception {
        DeviceFamilyCreateBody b = mapper.readValue("{\"batteryType\":\"LITHIUM_ION_3V6\",\"batteryCapacity\":2600,\"batteryLowLevel\":3300," +
                "\"dynamicLocation\":true,\"dataEncrypted\":true,\"attributes\":[{\"type\":\"site\",\"params\":[{\"key\":\"building\",\"values\":[\"B1\"]}]}]}",
                DeviceFamilyCreateBody.class);
        assertEquals(DeviceBatType.LITHIUM_ION_3V6, b.getBatteryType());
        assertEquals(2600, b.getBatteryCapacity());
        assertEquals(3300, b.getBatteryLowLevel());
        assertTrue(b.isDynamicLocation());
        assertTrue(b.isDataEncrypted());
        assertEquals("building", b.getAttributes().getFirst().getParams().getFirst().getKey());

        // Update body: missing means keep
        DeviceFamilyUpdateBody u = mapper.readValue("{\"batteryCapacity\":0}", DeviceFamilyUpdateBody.class);
        assertEquals(0, u.getBatteryCapacity());
        assertNull(u.getBatteryType());
        assertNull(u.getBatteryLowLevel());
        assertNull(u.getDynamicLocation());
        assertNull(u.getDataEncrypted());
        assertNull(u.getAttributes());

        // Family defaults and clone
        DeviceFamily f = DeviceFamily.newDeviceFamily("u", DeviceFamilyScope.PERSONAL, 1);
        assertEquals(DeviceBatType.UNKNOWN_BATTERY_TYPE, f.getBatteryType());
        assertTrue(f.getAttributes().isEmpty());
        f.setBatteryCapacity(1000);
        f.setDynamicLocation(true);
        f.getAttributes().add(attr("site", kv("building", "B1")));
        DeviceFamily c = f.clone();
        assertEquals(1000, c.getBatteryCapacity());
        assertTrue(c.isDynamicLocation());
        c.getAttributes().getFirst().getParams().getFirst().getValues().set(0, "changed");
        assertEquals("B1", f.getAttributes().getFirst().getParams().getFirst().getValues().getFirst(), "deep copy");
        // Family loaded from an old document
        DeviceFamily old = new DeviceFamily();
        assertEquals(DeviceBatType.UNKNOWN_BATTERY_TYPE, old.getBatteryType());
        assertNotNull(old.getAttributes());
    }

    @Test
    public void testEncryptionLockedOnUpdate() throws Exception {
        DevFamilyField enc = field("secret", DeviceFamilyFieldType.STRING, null);
        enc.setEncrypted(true);
        DevFamilyField clear = field("clear", DeviceFamilyFieldType.DOUBLE, null);
        List<DevFamilyField> previous = List.of(enc, clear);

        // Same flags, description change and removal are accepted
        DevFamilyField enc2 = enc.clone();
        enc2.setDescription("changed");
        assertDoesNotThrow(() -> DeviceFamilyService.checkEncryptionUnchanged(previous, List.of(enc2, clear.clone())));
        assertDoesNotThrow(() -> DeviceFamilyService.checkEncryptionUnchanged(previous, List.of(clear.clone())));
        assertDoesNotThrow(() -> DeviceFamilyService.checkEncryptionUnchanged(previous,
                List.of(enc.clone(), clear.clone(), field("added", DeviceFamilyFieldType.INTEGER, null))));

        // Encryption removed or added on an existing field
        DevFamilyField decrypted = enc.clone();
        decrypted.setEncrypted(false);
        assertSlug("dev-family-field-encrypt-lock", ITParseException.class,
                () -> DeviceFamilyService.checkEncryptionUnchanged(previous, List.of(decrypted, clear.clone())));
        DevFamilyField encrypted = clear.clone();
        encrypted.setEncrypted(true);
        assertSlug("dev-family-field-encrypt-lock", ITParseException.class,
                () -> DeviceFamilyService.checkEncryptionUnchanged(previous, List.of(enc.clone(), encrypted)));
        // A field added by an update can be encrypted, its data only start arriving from that moment
        DevFamilyField added = field("added", DeviceFamilyFieldType.STRING, null);
        added.setEncrypted(true);
        assertDoesNotThrow(() -> DeviceFamilyService.checkEncryptionUnchanged(previous, List.of(enc.clone(), clear.clone(), added)));
    }

    @Test
    public void testAggregationCompatibility() throws Exception {
        // Count-like aggregations are accepted on string arrays
        DevFamilyField f = field("events", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COUNT);
        f.setIsArray(true);
        assertEquals(1, deviceFamilyService.validateDataStruct(List.of(f), "test").size());
        assertEquals(1, deviceFamilyService.validateDataStruct(List.of(
                field("counter", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.COUNTER)), "test").size());
    }

    @Test
    public void testCompactAggregation() throws Exception {
        // Compact is accepted on every type, arrays included, and is kept as is
        DevFamilyField tags = field("tags", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COMPACT);
        tags.setIsArray(true);
        DevFamilyField lat = field("latitude", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.COMPACT);
        lat.setUnit(DeviceFamilyFieldUnit.LATITUDE);
        DevFamilyField lon = field("longitude", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.COMPACT);
        lon.setUnit(DeviceFamilyFieldUnit.LONGITUDE);
        DevFamilyField label = field("label", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COMPACT);
        label.setEncrypted(true);
        ArrayList<DevFamilyField> r = deviceFamilyService.validateDataStruct(List.of(
                field("state", DeviceFamilyFieldType.STRING, DeviceFamilyAggregation.COMPACT),
                field("open", DeviceFamilyFieldType.BOOLEAN, DeviceFamilyAggregation.COMPACT),
                field("mode", DeviceFamilyFieldType.INTEGER, DeviceFamilyAggregation.COMPACT),
                tags), "test");
        r.addAll(deviceFamilyService.validateDataStruct(List.of(lat, lon, label), "test"));
        assertEquals(7, r.size());
        assertTrue(r.stream().allMatch(f -> f.getAggregation() == DeviceFamilyAggregation.COMPACT));
        assertEquals(DeviceFamilyFieldUnit.LATITUDE, r.get(4).getUnit());

        // JSON value and properties
        assertEquals("\"compact\"", mapper.writeValueAsString(DeviceFamilyAggregation.COMPACT));
        assertEquals(DeviceFamilyAggregation.COMPACT, mapper.readValue("\"compact\"", DeviceFamilyAggregation.class));
        assertFalse(DeviceFamilyAggregation.COMPACT.isNumericOnly());
        assertTrue(DeviceFamilyAggregation.COMPACT.isArrayCompatible());
        assertTrue(DeviceFamilyAggregation.COMPACT.isPositionAware());
        assertFalse(DeviceFamilyAggregation.NONE.isPositionAware());
    }

    // ==========================================================================
    // Hierarchy, tags, decoder, free text

    @Test
    public void testHierarchyNormalization() throws Exception {
        DevFamilyHierarchy h = new DevFamilyHierarchy();
        h.setVendor("  MileSight  ");
        h.setType(new ArrayList<>(List.of("Temperature", "temperature", " ", "Humidity")));
        h.setModel("EM300  TH");
        DevFamilyHierarchy n = deviceFamilyService.validateHierarchy(h, "test");
        assertEquals("milesight", n.getVendor());
        assertEquals(List.of("temperature", "humidity"), n.getType());
        assertEquals("em300 th", n.getModel());
        assertEquals("", n.getVersion());

        h.setVendor(null);
        assertSlug("dev-family-vendor-required", ITParseException.class, () -> deviceFamilyService.validateHierarchy(h, "test"));
        h.setVendor("vendor#1");
        assertSlug("dev-family-hierarchy-invalid", ITParseException.class, () -> deviceFamilyService.validateHierarchy(h, "test"));
        h.setVendor("ok");
        h.setType(new ArrayList<>(List.of("a", "b", "c", "d")));
        assertSlug("dev-family-too-many-types", ITParseException.class, () -> deviceFamilyService.validateHierarchy(h, "test"));
    }

    @Test
    public void testTags() throws Exception {
        assertEquals(List.of("indoor", "lorawan"), deviceFamilyService.validateTags(List.of("Indoor", "indoor", "LoRaWAN", ""), "test"));
        assertSlug("dev-family-too-many-tags", ITParseException.class,
                () -> deviceFamilyService.validateTags(List.of("a", "b", "c", "d"), "test"));
        assertSlug("dev-family-tag-invalid", ITParseException.class,
                () -> deviceFamilyService.validateTags(List.of("bad;tag"), "test"));
    }

    @Test
    public void testDecoder() throws Exception {
        assertEquals(DeviceFamilyDecoderType.OBJECT,
                deviceFamilyService.validateDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.OBJECT)).getType());
        assertSlug("dev-family-decoder-required", ITParseException.class, () -> deviceFamilyService.validateDecoder(null));
        assertSlug("dev-family-decoder-not-impl", ITParseException.class,
                () -> deviceFamilyService.validateDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.JAVASCRIPT)));
        assertSlug("dev-family-decoder-invalid", ITParseException.class,
                () -> deviceFamilyService.validateDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.UNKNOWN)));
    }

    @Test
    public void testFreeTextAndInjections() throws Exception {
        assertEquals("My family", deviceFamilyService.validateName("  My family ", "test"));
        assertSlug("dev-family-name-required", ITParseException.class, () -> deviceFamilyService.validateName("  ", "test"));
        assertSlug("dev-family-name-too-long", ITParseException.class, () -> deviceFamilyService.validateName("x".repeat(101), "test"));
        assertSlug("dev-family-icon-invalid", ITParseException.class, () -> deviceFamilyService.validateIcon("icon<x>", "test"));

        assertSlug("dev-family-suspicious-input", ITHackerException.class,
                () -> deviceFamilyService.validateDescription("hello <script>alert(1)</script>", "test"));
        assertSlug("dev-family-suspicious-input", ITHackerException.class,
                () -> deviceFamilyService.validateName("<img src=x onerror=alert(1)>", "test"));
        assertSlug("dev-family-suspicious-input", ITHackerException.class,
                () -> deviceFamilyService.validateTags(List.of("{\"$gt\": \"\"}"), "test"));
        // A regular description with symbols is accepted
        assertEquals("Temp < 30 and price $10", deviceFamilyService.validateDescription("Temp < 30 and price $10", "test"));
    }

    // ==========================================================================
    // Units and aggregations catalogs

    @Test
    public void testUnitCatalog() throws Exception {
        List<DeviceFamilyUnitCategoryResponseItf> all = deviceFamilyService.getUnitCatalog(null);
        assertEquals(DeviceFamilyUnitCategory.values().length - 1, all.size());
        int count = 0;
        for ( DeviceFamilyUnitCategoryResponseItf c : all ) {
            assertFalse(c.getUnits().isEmpty(), "empty category " + c.getCategory());
            count += c.getUnits().size();
        }
        assertEquals(DeviceFamilyFieldUnit.values().length - 1, count);

        List<DeviceFamilyUnitCategoryResponseItf> temp = deviceFamilyService.getUnitCatalog("Temperature");
        assertEquals(1, temp.size());
        assertEquals("dev-unit-cat-temperature", temp.getFirst().getSlug());
        DeviceFamilyUnitResponseItf celsius = temp.getFirst().getUnits().getFirst();
        assertEquals("celsius", celsius.getValue());
        assertEquals("dev-unit-celsius", celsius.getSlug());
        assertEquals("dev-unit-celsius-note", celsius.getNoteDetail());

        String json = mapper.writeValueAsString(temp);
        assertTrue(json.contains("\"category\":\"temperature\""));
        assertTrue(json.contains("\"note-detail\":\"dev-unit-celsius-note\""));

        assertSlug("dev-family-unit-cat-invalid", ITParseException.class, () -> deviceFamilyService.getUnitCatalog("weather"));
    }

    @Test
    public void testAggregationCatalog() throws Exception {
        List<DeviceFamilyAggregationResponseItf> all = deviceFamilyService.getAggregationCatalog();
        assertEquals(DeviceFamilyAggregation.values().length - 1, all.size());
        DeviceFamilyAggregationResponseItf avg = all.stream().filter(a -> a.getValue().equals("avg_min_max")).findFirst().orElseThrow();
        assertEquals("dev-aggr-avg-min-max", avg.getSlug());
        assertEquals("dev-aggr-avg-min-max-note", avg.getNoteDetail());
        assertTrue(avg.isNumericOnly());
        assertFalse(avg.isArrayCompatible());
        assertTrue(mapper.writeValueAsString(avg).contains("\"note-detail\":\"dev-aggr-avg-min-max-note\""));
        DeviceFamilyAggregationResponseItf compact = all.stream().filter(a -> a.getValue().equals("compact")).findFirst().orElseThrow();
        assertEquals("dev-aggr-compact", compact.getSlug());
        assertEquals("dev-aggr-compact-note", compact.getNoteDetail());
        assertFalse(compact.isNumericOnly());
        assertTrue(compact.isArrayCompatible());
    }

    // ==========================================================================
    // Group access (hierarchy from the users module)

    private GroupsHierarchySimplified node(String id, GroupsHierarchySimplified... children) {
        GroupsHierarchySimplified n = new GroupsHierarchySimplified();
        n.setShortId(id);
        n.setChildren(new ArrayList<>(List.of(children)));
        return n;
    }

    @Test
    public void testFlattenGroups() {
        // A > B > C, A > D, and D also given directly (multiple paths to the same group)
        GroupsHierarchySimplified d = node("D");
        List<GroupsHierarchySimplified> roots = List.of(node("A", node("B", node("C")), d), d);
        Set<String> groups = new HashSet<>();
        DeviceFamilyService.flattenGroups(roots, groups);
        assertEquals(Set.of("A", "B", "C", "D"), groups);

        groups.clear();
        DeviceFamilyService.flattenGroups(null, groups);
        assertTrue(groups.isEmpty());
    }

    @Test
    public void testAccessGroups() throws Exception {
        // Sub-groups of the user groups give access to the shared families
        when(userGroupRolesService.getAvailableGroups("user", true, true, false))
                .thenReturn(List.of(node("parent", node("child", node("grandchild")))));
        assertEquals(Set.of("parent", "child", "grandchild"), deviceFamilyService.getAccessGroups("user", false));

        // Unresolvable hierarchy: no shared access instead of a failure
        when(userGroupRolesService.getAvailableGroups("broken", true, true, false))
                .thenThrow(new ITParseException("user-group-missing-elements"));
        assertTrue(deviceFamilyService.getAccessGroups("broken", false).isEmpty());

        // God admin sees everything, the hierarchy is not computed
        assertTrue(deviceFamilyService.getAccessGroups("admin", true).isEmpty());
        verify(userGroupRolesService, never()).getAvailableGroups(eq("admin"), anyBoolean(), anyBoolean(), anyBoolean());
    }

    @Test
    public void testFamilyAssignable() throws Exception {
        final String publicId = "aaaaaaaaaaaaaaaaaaaaaaaa";
        final String ownedId = "bbbbbbbbbbbbbbbbbbbbbbbb";
        final String foreignId = "cccccccccccccccccccccccc";
        final String sharedId = "dddddddddddddddddddddddd";
        final String hiddenId = "eeeeeeeeeeeeeeeeeeeeeeee";
        final String unknownId = "ffffffffffffffffffffffff";

        User user = mock(User.class);
        lenient().when(user.getLogin()).thenReturn("user");
        lenient().when(userCommon.getUser("user")).thenReturn(user);
        lenient().when(userGroupRolesService.getAvailableGroups("user", true, true, false))
                .thenReturn(List.of(node("parent", node("child"))));

        DeviceFamily pub = DeviceFamily.newDeviceFamily("other", DeviceFamilyScope.PUBLIC, 0);
        DeviceFamily owned = DeviceFamily.newDeviceFamily("user", DeviceFamilyScope.PERSONAL, 0);
        DeviceFamily foreign = DeviceFamily.newDeviceFamily("other", DeviceFamilyScope.PERSONAL, 0);
        DeviceFamily shared = DeviceFamily.newDeviceFamily("other", DeviceFamilyScope.SHARED, 0);
        shared.setSharedWith(new ArrayList<>(List.of("child")));
        DeviceFamily hidden = DeviceFamily.newDeviceFamily("other", DeviceFamilyScope.SHARED, 0);
        hidden.setSharedWith(new ArrayList<>(List.of("elsewhere")));
        lenient().when(deviceFamilyCache.getFamily(publicId)).thenReturn(pub);
        lenient().when(deviceFamilyCache.getFamily(ownedId)).thenReturn(owned);
        lenient().when(deviceFamilyCache.getFamily(foreignId)).thenReturn(foreign);
        lenient().when(deviceFamilyCache.getFamily(sharedId)).thenReturn(shared);
        lenient().when(deviceFamilyCache.getFamily(hiddenId)).thenReturn(hidden);
        lenient().when(deviceFamilyCache.getFamily(unknownId)).thenThrow(new ITNotFoundException("dev-family-not-found"));

        // Public, owned personal and shared with a sub-group of the user groups are accepted
        assertDoesNotThrow(() -> deviceFamilyService.checkFamilyAssignable("user", publicId));
        assertDoesNotThrow(() -> deviceFamilyService.checkFamilyAssignable("user", ownedId));
        assertDoesNotThrow(() -> deviceFamilyService.checkFamilyAssignable("user", sharedId));

        // Foreign personal and shared with a group not visible are refused
        assertSlug("dev-family-assign-forbidden", ITRightException.class,
                () -> deviceFamilyService.checkFamilyAssignable("user", foreignId));
        assertSlug("dev-family-assign-forbidden", ITRightException.class,
                () -> deviceFamilyService.checkFamilyAssignable("user", hiddenId));

        // Unknown family and invalid id
        assertSlug("dev-family-not-found", ITNotFoundException.class,
                () -> deviceFamilyService.checkFamilyAssignable("user", unknownId));
        assertSlug("dev-family-invalid-id", ITParseException.class,
                () -> deviceFamilyService.checkFamilyAssignable("user", "{\"$ne\": null}"));
    }

    @Test
    public void testTagPrefixValidation() throws Exception {
        // Prefix is checked before any database access, regex characters are refused
        ITParseException p = assertThrows(ITParseException.class,
                () -> deviceFamilyService.getTags("u", false, ".*", null, null, null, null));
        assertEquals("dev-family-tag-invalid", p.getMessage());
        assertThrows(ITParseException.class,
                () -> deviceFamilyService.getTags("u", false, "a".repeat(33), null, null, null, null));
        ITHackerException h = assertThrows(ITHackerException.class,
                () -> deviceFamilyService.getTags("u", false, "{\"$where\": 1}", null, null, null, null));
        assertEquals("dev-family-suspicious-input", h.getMessage());
        verify(userGroupRolesService, never()).getAvailableGroups(anyString(), anyBoolean(), anyBoolean(), anyBoolean());
    }

    @Test
    public void testI18nCoverage() throws Exception {
        String i18n = Files.readString(Path.of("doc/modules/devices/i18n.md"));
        ArrayList<String> missing = new ArrayList<>();
        for ( DeviceFamilyUnitCategory c : DeviceFamilyUnitCategory.values() ) {
            if ( c == DeviceFamilyUnitCategory.UNKNOWN ) continue;
            if ( !i18n.contains("\"" + c.getSlug() + "\":") ) missing.add(c.getSlug());
        }
        for ( DeviceFamilyFieldUnit u : DeviceFamilyFieldUnit.values() ) {
            if ( u == DeviceFamilyFieldUnit.UNKNOWN ) continue;
            if ( !i18n.contains("\"" + u.getSlug() + "\":") ) missing.add(u.getSlug());
            if ( !i18n.contains("\"" + u.getNoteDetail() + "\":") ) missing.add(u.getNoteDetail());
        }
        for ( DeviceFamilyAggregation a : DeviceFamilyAggregation.values() ) {
            if ( a == DeviceFamilyAggregation.UNKNOWN ) continue;
            if ( !i18n.contains("\"" + a.getSlug() + "\":") ) missing.add(a.getSlug());
            if ( !i18n.contains("\"" + a.getNoteDetail() + "\":") ) missing.add(a.getNoteDetail());
        }
        assertTrue(missing.isEmpty(), "missing i18n entries: " + missing);
    }

    @Test
    public void testSkillI18nSync() throws Exception {
        // The front-end skill carries its own copy of the translations, it must contain every key of the module
        // The device management section (last section of the module file) belongs to the device management skill
        String module = Files.readString(Path.of("doc/modules/devices/i18n.md")).split("\n### Device management\n")[0];
        String skill = Files.readString(Path.of("doc/modules/devices/skills/skill_device_family_management/assets/i18n.md"));
        String code = Files.readString(Path.of("doc/modules/devices/skills/skill_device_family_management/assets/device_family.md"));
        ArrayList<String> missing = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\"([a-z0-9-]+)\":", java.util.regex.Pattern.MULTILINE).matcher(module);
        int count = 0;
        while ( m.find() ) {
            count++;
            if ( !skill.contains("\"" + m.group(1) + "\":") ) missing.add(m.group(1));
        }
        // UI keys used in the skill code examples must be translated too
        m = java.util.regex.Pattern.compile("'(dev-family-ui-[a-z0-9-]+)'").matcher(code);
        while ( m.find() ) {
            if ( !skill.contains("\"" + m.group(1) + "\":") ) missing.add(m.group(1));
        }
        assertTrue(count > 400, "module i18n keys not found");
        assertTrue(missing.isEmpty(), "missing skill i18n entries: " + missing);
    }

    // ==========================================================================

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    private void assertSlug(String slug, Class<? extends Exception> expected, Action action) {
        Exception x = assertThrows(Exception.class, action::run);
        assertInstanceOf(expected, x, "unexpected exception " + x.getClass().getSimpleName() + " " + x.getMessage());
        assertEquals(slug, x.getMessage());
    }
}
