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
package com.disk91.devices.tests;

import com.disk91.common.tests.CommonTestsService;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.*;
import com.disk91.devices.api.interfaces.*;
import com.disk91.devices.interfaces.*;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.common.api.interfaces.AddressGeocodingBody;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.interfaces.KeyValues;
import com.disk91.common.services.GoogleAddressGeocodingService;
import com.disk91.devices.config.DevicesConfig;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.entities.sub.DevGroupAssociated;
import com.disk91.devices.mdb.repositories.DevicesHistoryRepository;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.devices.services.DeviceCache;
import com.disk91.devices.services.DeviceManagementService;
import com.disk91.devices.services.DevicesNwkCache;
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DevFamilyHierarchy;
import com.disk91.devices.mdb.repositories.DeviceFamilyRepository;
import com.disk91.devices.services.DeviceFamilyCache;
import com.disk91.devices.services.DeviceFamilyService;
import com.disk91.groups.api.interfaces.GroupCreationBody;
import com.disk91.groups.api.interfaces.GroupUpdateBody;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.groups.mdb.repositories.GroupRepository;
import com.disk91.groups.services.GroupsChangeServices;
import com.disk91.groups.services.GroupsServices;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCache;
import com.disk91.users.services.UsersRolesCache;
import com.disk91.users.tests.UsersTestsService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Functional tests of the device family management, executed when common.test.enabled is true.
 * Uses the test user created by the users module tests, gives it the required roles and groups for the
 * time of the tests and restores it at the end.
 *
 * Test plan:
 *  1. Personal family creation, retrieval, structure normalization
 *  2. Input validation: name, fields, enums coherence, decoder, sharing on personal scope
 *  3. Hacking attempts: script injection, NoSQL operator injection
 *  4. Scope rights: public requires god admin, shared requires group admin
 *  5. Sharing rights: owned group accepted, foreign group and virtual group rejected
 *  6. Visibility: foreign personal / foreign shared hidden, public visible, family shared with a sub-group of a
 *     user group visible (group hierarchy), god admin sees all
 *  6b. Group default family: public, owned personal and visible shared families accepted, foreign personal,
 *     not visible shared, invalid or unknown ids rejected, on group update and creation
 *  7. Update: owner update, version kept, field encryption chosen when the field is created and locked afterward (boolean refused), device characteristic fields (battery, position), device defaults (battery, location, encryption, attributes), foreign update refused, god admin update allowed
 *  8. Search and hierarchy navigation: vendor / type / model / version, tags, name, accessible tag list
 *  9. Deletion: foreign refused, owner accepted, not found afterward
 * 10. Devices: group list rights (device read role), instances collapsed into the master device, pagination,
 *     sub-groups, cross-group search (name, ids, attribute, state, tag), detail rights and hidden attributes,
 *     technical update (validation, XSS, location, family, billing group, communication id, data encryption
 *     switch), associated groups add / remove, public id, logical deletion
 */
@Service
public class DevicesTestsService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String TEST_VENDOR = "itc-test-vendor";
    public static final String TEST_FOREIGN_OWNER = "itc-test-foreign-owner";
    public static final String TEST_GROUP_NAME = "itc-test-devices-family-group";
    public static final String TEST_FOREIGN_GROUP_NAME = "itc-test-devices-family-foreign-group";
    public static final String TEST_SUB_GROUP_NAME = "itc-test-devices-family-sub-group";
    public static final String TEST_DEVICE_PREFIX = "itc-test-device-";

    @Autowired
    protected CommonTestsService commonTestsService;

    @Autowired
    protected DeviceFamilyService deviceFamilyService;

    @Autowired
    protected DeviceFamilyRepository deviceFamilyRepository;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Autowired
    protected UserCache userCache;

    @Autowired
    protected GroupsServices groupsServices;

    @Autowired
    protected GroupRepository groupRepository;

    @Autowired
    protected GroupsChangeServices groupsChangeServices;

    @Autowired
    protected DeviceManagementService deviceManagementService;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DevicesHistoryRepository devicesHistoryRepository;

    @Autowired
    protected DevicesNwkCache devicesNwkCache;

    @Autowired
    protected DevicesConfig devicesConfig;

    @Autowired
    protected GoogleAddressGeocodingService googleAddressGeocodingService;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected MeterRegistry meterRegistry;

    // User state to be restored at the end of the tests
    private ArrayList<String> savedRoles = null;
    private ArrayList<String> savedGroups = null;

    @FunctionalInterface
    protected interface TestAction {
        void run() throws Exception;
    }

    // ================================================================================================================
    // Test helpers
    // ================================================================================================================

    /**
     * Run an action expected to fail with a given exception and slug
     * @param label - test description
     * @param expected - expected exception class
     * @param slug - expected exception message, null to not check it
     * @param action - the action to run
     * @throws ITParseException - when the action succeeds or fails differently
     */
    protected void expectFailure(String label, Class<? extends Exception> expected, String slug, TestAction action)
            throws ITParseException {
        try {
            action.run();
        } catch (Exception x) {
            if ( expected.isInstance(x) && (slug == null || slug.equals(x.getMessage())) ) {
                commonTestsService.success("[devices] {} rejected as expected ({})", label, x.getMessage());
                return;
            }
            commonTestsService.error("[devices] {} failed with unexpected {} {}", label, x.getClass().getSimpleName(), x.getMessage());
            throw new ITParseException("[devices] " + label + " unexpected error " + x.getMessage());
        }
        commonTestsService.error("[devices] {} accepted but should be rejected", label);
        throw new ITParseException("[devices] " + label + " accepted but should be rejected");
    }

    /**
     * Throw a test failure when the condition is false
     * @param condition - condition to verify
     * @param label - test description
     * @throws ITParseException - when the condition is false
     */
    protected void check(boolean condition, String label) throws ITParseException {
        if ( !condition ) {
            commonTestsService.error("[devices] {} check failed", label);
            throw new ITParseException("[devices] " + label + " check failed");
        }
        commonTestsService.success("[devices] {} verified", label);
    }

    /**
     * Build a valid field
     */
    protected DevFamilyField field(String name, DeviceFamilyFieldType type, DeviceFamilyFieldUnit unit, DeviceFamilyAggregation aggregation) {
        DevFamilyField f = new DevFamilyField();
        f.setName(name);
        f.setDescription("test field " + name);
        f.setType(type);
        f.setUnit(unit);
        f.setAggregation(aggregation);
        return f;
    }

    /**
     * Build a valid creation body for the given scope
     */
    protected DeviceFamilyCreateBody validBody(String name, DeviceFamilyScope scope) {
        DeviceFamilyCreateBody b = new DeviceFamilyCreateBody();
        b.setScope(scope);
        b.setName(name);
        b.setDescription("Device family created by functional tests");
        b.setIcon("thermometer");
        b.setDataStruct(new ArrayList<>(List.of(
                field("temperature", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.CELSIUS, DeviceFamilyAggregation.AVG_MIN_MAX),
                field("humidity", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.PERCENT_RH, DeviceFamilyAggregation.AVG_MIN_MAX),
                field("battery", DeviceFamilyFieldType.INTEGER, null, null)
        )));
        b.setDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.OBJECT));
        b.setTags(new ArrayList<>(List.of("Indoor", "itc-test")));
        DevFamilyHierarchy h = new DevFamilyHierarchy();
        h.setVendor("  ITC-Test-Vendor ");
        h.setType(new ArrayList<>(List.of("Temperature", "humidity", "temperature")));
        h.setModel("TH-100");
        h.setVersion("V1");
        b.setHierarchy(h);
        return b;
    }

    /**
     * Find or create a test group by name
     */
    protected Group getOrCreateGroup(String name, String owner) throws ITParseException {
        Group g = groupRepository.findOneGroupByName(name);
        if ( g != null ) return g;
        try {
            g = new Group();
            g.init(name, "Group created by device family tests", groupsServices.getNewShortId(), "en", false);
            g.setCreationBy(owner);
            groupsServices.saveGroup(g);
            return g;
        } catch (ITTooManyException x) {
            throw new ITParseException("[devices] failed to create test group " + x.getMessage());
        }
    }

    /**
     * Find or create a test group by name, attached under a parent group
     */
    protected Group getOrCreateSubGroup(String name, Group parent, String owner) throws ITParseException {
        Group g = groupRepository.findOneGroupByName(name);
        if ( g != null ) return g;
        try {
            g = new Group();
            g.init(name, "Sub-group created by device family tests", groupsServices.getNewShortId(), "en", false);
            g.setCreationBy(owner);
            g.addUnderGroup(parent, 16);
            groupsServices.saveGroup(g);
            // The parent hierarchy cache must see the new child
            groupsServices.flushGroup(parent.getShortId());
            return g;
        } catch (ITTooManyException x) {
            throw new ITParseException("[devices] failed to create test sub-group " + x.getMessage());
        }
    }

    /**
     * Remove the families created by previous executions
     */
    protected void cleanFamilies() {
        ArrayList<DeviceFamily> toDelete = new ArrayList<>();
        toDelete.addAll(deviceFamilyRepository.findDeviceFamiliesByOwner(TEST_FOREIGN_OWNER));
        toDelete.addAll(deviceFamilyRepository.findDeviceFamiliesByOwner(UsersTestsService.testNormalUserLogin));
        for ( DeviceFamily f : toDelete ) {
            deviceFamilyRepository.deleteById(f.getId());
            deviceFamilyCache.flushFamily(f.getId());
        }
    }

    // ================================================================================================================
    // Tests
    // ================================================================================================================

    /**
     * Run the device family functional tests
     * @throws ITParseException - on the first test failure
     */
    public void runTests() throws ITParseException {

        final HttpServletRequest req = commonTestsService.fakeRequest;
        final String login = UsersTestsService.testNormalUserLogin;
        if ( login == null || login.isEmpty() ) throw new ITParseException("[devices] users tests must run first");

        // ------------------------------------------------------------------
        // Setup: device admin role, one owned group, one foreign group
        commonTestsService.info("[devices] Setup device family tests");
        cleanFamilies();
        Group ownedGroup = getOrCreateGroup(TEST_GROUP_NAME, login);
        Group foreignGroup = getOrCreateGroup(TEST_FOREIGN_GROUP_NAME, TEST_FOREIGN_OWNER);
        Group subGroup = getOrCreateSubGroup(TEST_SUB_GROUP_NAME, ownedGroup, login);
        try {
            User u = userCache.getUser(login);
            savedRoles = new ArrayList<>(u.getRoles());
            savedGroups = ( u.getGroups() != null ) ? new ArrayList<>(u.getGroups()) : new ArrayList<>();
            u.addRole(UsersRolesCache.StandardRoles.ROLE_DEVICE_ADMIN);
            // Local group admin is needed to update the test groups (default family)
            u.addRole(UsersRolesCache.StandardRoles.ROLE_GROUP_LADMIN);
            if ( u.getGroups() == null ) u.setGroups(new ArrayList<>());
            if ( !u.getGroups().contains(ownedGroup.getShortId()) ) u.getGroups().add(ownedGroup.getShortId());
            userCache.saveUser(u);
        } catch (ITNotFoundException x) {
            throw new ITParseException("[devices] test user not found");
        }

        // ------------------------------------------------------------------
        // 1. Personal family creation
        commonTestsService.info("[devices] 1. Personal device family creation");
        DeviceFamilyResponseItf personal;
        try {
            personal = deviceFamilyService.createFamily(login, false, false, validBody("ITC Test Personal", DeviceFamilyScope.PERSONAL), req);
        } catch (Exception x) {
            commonTestsService.error("[devices] Personal family creation failed {}", x.getMessage());
            throw new ITParseException("[devices] personal family creation failed " + x.getMessage());
        }
        final String personalId = personal.getId();
        check(personal.getVersion() == DeviceFamily.DEVICE_FAMILY_VERSION, "Personal family structure version");
        check(login.equals(personal.getOwner()) && personal.isEditable(), "Personal family owner");
        check(TEST_VENDOR.equals(personal.getHierarchy().getVendor()), "Vendor normalization");
        check(personal.getHierarchy().getType().size() == 2, "Type deduplication");
        check(personal.getTags().contains("indoor"), "Tags normalization");
        check(personal.getDataStruct().get(2).getUnit() == DeviceFamilyFieldUnit.NONE
                && personal.getDataStruct().get(2).getAggregation() == DeviceFamilyAggregation.NONE, "Field defaults");
        try {
            DeviceFamilyResponseItf r = deviceFamilyService.getFamily(login, false, personalId, req);
            check(r.getDataStruct().size() == 3, "Personal family retrieval");
        } catch (Exception x) {
            throw new ITParseException("[devices] personal family retrieval failed " + x.getMessage());
        }

        // ------------------------------------------------------------------
        // 2. Input validation
        commonTestsService.info("[devices] 2. Input validation");
        expectFailure("Empty name", ITParseException.class, "dev-family-name-required", () -> {
            DeviceFamilyCreateBody b = validBody(" ", DeviceFamilyScope.PERSONAL);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Missing scope", ITParseException.class, "dev-family-scope-required", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", null);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Unknown scope", ITParseException.class, "dev-family-scope-invalid", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.fromValue("everybody"));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Duplicated field name", ITParseException.class, "dev-family-field-name-dup", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.getDataStruct().add(field("temperature", DeviceFamilyFieldType.DOUBLE, null, null));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Invalid field name", ITParseException.class, "dev-family-field-name-invalid", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.getDataStruct().add(field("temp.sub", DeviceFamilyFieldType.DOUBLE, null, null));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Unknown unit", ITParseException.class, "dev-family-field-unit-invalid", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.getDataStruct().add(field("speed", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.fromValue("furlong/fortnight"), null));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Missing field type", ITParseException.class, "dev-family-field-type-invalid", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.getDataStruct().add(field("status", null, null, null));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Numeric aggregation on string", ITParseException.class, "dev-family-field-aggr-type", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.getDataStruct().add(field("status", DeviceFamilyFieldType.STRING, null, DeviceFamilyAggregation.SUM));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Numeric aggregation on array", ITParseException.class, "dev-family-field-aggr-array", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            DevFamilyField f = field("samples", DeviceFamilyFieldType.DOUBLE, null, DeviceFamilyAggregation.AVG_MIN_MAX);
            f.setIsArray(true);
            b.getDataStruct().add(f);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Missing decoder", ITParseException.class, "dev-family-decoder-required", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.setDecoder(null);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Not implemented decoder", ITParseException.class, "dev-family-decoder-not-impl", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.setDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.JAVASCRIPT));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Missing vendor", ITParseException.class, "dev-family-vendor-required", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.getHierarchy().setVendor("");
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Groups on personal scope", ITParseException.class, "dev-family-shared-not-allowed", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.setSharedWith(new ArrayList<>(List.of(ownedGroup.getShortId())));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Invalid id format", ITParseException.class, "dev-family-invalid-id", () ->
            deviceFamilyService.getFamily(login, false, "../../etc", req)
        );
        expectFailure("Unknown id", ITNotFoundException.class, "dev-family-not-found", () ->
            deviceFamilyService.getFamily(login, false, "000000000000000000000000", req)
        );

        // ------------------------------------------------------------------
        // 3. Hacking attempts
        commonTestsService.info("[devices] 3. Hacking attempts");
        expectFailure("Script injection in description", ITHackerException.class, "dev-family-suspicious-input", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test", DeviceFamilyScope.PERSONAL);
            b.setDescription("nice <script>alert(1)</script>");
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("NoSQL injection in search", ITHackerException.class, "dev-family-suspicious-input", () -> {
            DeviceFamilySearchBody s = new DeviceFamilySearchBody();
            s.setVendor("{\"$ne\": null}");
            deviceFamilyService.searchFamilies(login, false, s, req);
        });

        // ------------------------------------------------------------------
        // 4. Scope rights
        commonTestsService.info("[devices] 4. Scope rights");
        expectFailure("Public without god admin", ITRightException.class, "dev-family-public-forbidden", () ->
            deviceFamilyService.createFamily(login, false, true, validBody("ITC Test Public", DeviceFamilyScope.PUBLIC), req)
        );
        expectFailure("Shared without group admin", ITRightException.class, "dev-family-shared-forbidden", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Shared", DeviceFamilyScope.SHARED);
            b.setSharedWith(new ArrayList<>(List.of(ownedGroup.getShortId())));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        String publicId;
        try {
            DeviceFamilyCreateBody b = validBody("ITC Test Public", DeviceFamilyScope.PUBLIC);
            b.getHierarchy().setModel("PUB-200");
            b.getHierarchy().setVersion("v2");
            publicId = deviceFamilyService.createFamily(login, true, false, b, req).getId();
            commonTestsService.success("[devices] Public family created by god admin");
        } catch (Exception x) {
            throw new ITParseException("[devices] public family creation failed " + x.getMessage());
        }

        // ------------------------------------------------------------------
        // 5. Sharing rights
        commonTestsService.info("[devices] 5. Sharing rights");
        String sharedId;
        try {
            DeviceFamilyCreateBody b = validBody("ITC Test Shared", DeviceFamilyScope.SHARED);
            b.setSharedWith(new ArrayList<>(List.of(ownedGroup.getShortId())));
            DeviceFamilyResponseItf r = deviceFamilyService.createFamily(login, false, true, b, req);
            sharedId = r.getId();
            check(r.getSharedWith().size() == 1, "Shared family with owned group");
            check(r.getSharedGroups().size() == 1 && TEST_GROUP_NAME.equals(r.getSharedGroups().getFirst().getName()),
                    "Shared group name resolved for the owner");
        } catch (Exception x) {
            throw new ITParseException("[devices] shared family creation failed " + x.getMessage());
        }
        expectFailure("Shared with foreign group", ITRightException.class, "dev-family-group-forbidden", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Shared", DeviceFamilyScope.SHARED);
            b.setSharedWith(new ArrayList<>(List.of(foreignGroup.getShortId())));
            deviceFamilyService.createFamily(login, false, true, b, req);
        });
        expectFailure("Shared with virtual group", ITParseException.class, "dev-family-group-virtual", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Shared", DeviceFamilyScope.SHARED);
            b.setSharedWith(new ArrayList<>(List.of(Group.getVirutalGroup(login))));
            deviceFamilyService.createFamily(login, false, true, b, req);
        });
        expectFailure("Shared with unknown group", ITParseException.class, "dev-family-group-not-found", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Shared", DeviceFamilyScope.SHARED);
            b.setSharedWith(new ArrayList<>(List.of("zzNotAGroupzz")));
            deviceFamilyService.createFamily(login, false, true, b, req);
        });
        expectFailure("Shared without group", ITParseException.class, "dev-family-shared-empty", () ->
            deviceFamilyService.createFamily(login, false, true, validBody("ITC Test Shared", DeviceFamilyScope.SHARED), req)
        );

        // ------------------------------------------------------------------
        // 6. Visibility, foreign families are created directly in database
        commonTestsService.info("[devices] 6. Visibility");
        DeviceFamily foreignPersonal = DeviceFamily.newDeviceFamily(TEST_FOREIGN_OWNER, DeviceFamilyScope.PERSONAL, Now.NowUtcMs());
        foreignPersonal.setName("ITC Test Foreign Personal");
        foreignPersonal.setDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.OBJECT));
        foreignPersonal.getHierarchy().setVendor(TEST_VENDOR);
        foreignPersonal.getHierarchy().setType(new ArrayList<>(List.of("secret")));
        foreignPersonal.getHierarchy().setModel("hidden-model");
        foreignPersonal.setTags(new ArrayList<>(List.of("itc-secret-tag")));
        foreignPersonal = deviceFamilyRepository.save(foreignPersonal);
        final String foreignPersonalId = foreignPersonal.getId();

        DeviceFamily foreignShared = foreignPersonal.clone();
        foreignShared.setId(null);
        foreignShared.setRevision(null);
        foreignShared.setScope(DeviceFamilyScope.SHARED);
        foreignShared.setName("ITC Test Foreign Shared");
        foreignShared.setSharedWith(new ArrayList<>(List.of(foreignGroup.getShortId())));
        foreignShared = deviceFamilyRepository.save(foreignShared);
        final String foreignSharedId = foreignShared.getId();

        // Shared by someone else with a sub-group of a user group: accessible through the group hierarchy
        DeviceFamily subShared = foreignPersonal.clone();
        subShared.setId(null);
        subShared.setRevision(null);
        subShared.setScope(DeviceFamilyScope.SHARED);
        subShared.setName("ITC Test Sub-group Shared");
        subShared.setSharedWith(new ArrayList<>(List.of(subGroup.getShortId())));
        subShared.getHierarchy().setType(new ArrayList<>(List.of("subshared")));
        subShared.getHierarchy().setModel("sub-model");
        subShared.setTags(new ArrayList<>(List.of("itc-sub-tag")));
        subShared = deviceFamilyRepository.save(subShared);
        final String subSharedId = subShared.getId();

        expectFailure("Read foreign personal family", ITRightException.class, "dev-family-read-forbidden", () ->
            deviceFamilyService.getFamily(login, false, foreignPersonalId, req)
        );
        expectFailure("Read foreign shared family", ITRightException.class, "dev-family-read-forbidden", () ->
            deviceFamilyService.getFamily(login, false, foreignSharedId, req)
        );
        try {
            DeviceFamilyResponseItf r = deviceFamilyService.getFamily(login, true, foreignPersonalId, req);
            check(r.isEditable(), "God admin reads and can edit foreign family");
            r = deviceFamilyService.getFamily(login, false, subSharedId, req);
            check(!r.isEditable(), "Family shared with a sub-group readable, not editable");
            check(r.getSharedGroups().size() == 1 && TEST_SUB_GROUP_NAME.equals(r.getSharedGroups().getFirst().getName()),
                    "Shared group name resolved for a reader");
            DeviceFamilySearchBody s = new DeviceFamilySearchBody();
            s.setVendor(TEST_VENDOR);
            DeviceFamilyListResponseItf l = deviceFamilyService.searchFamilies(login, false, s, req);
            check(l.getTotal() == 4, "Search returns owned, shared (sub-group included) and public families only");
            for ( DeviceFamilyListElementResponseItf e : l.getFamilies() ) {
                check(!e.getId().equals(foreignPersonalId) && !e.getId().equals(foreignSharedId), "Foreign family hidden in search");
            }
            l = deviceFamilyService.searchFamilies(login, true, s, req);
            check(l.getTotal() == 6, "God admin search returns all families");
            List<String> types = deviceFamilyService.getHierarchyValues(login, false, DeviceFamilyFilter.HierarchyLevel.TYPE, TEST_VENDOR, null, null, req);
            check(!types.contains("secret") && types.contains("subshared"), "Foreign types hidden in hierarchy, sub-group visible");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] visibility tests failed " + x.getMessage());
        }

        // ------------------------------------------------------------------
        // 6b. Group default family, the requester must be able to use the family
        commonTestsService.info("[devices] 6b. Group default family");
        final String unknownFamilyId = "0123456789abcdef01234567";
        final String subGroupId = subGroup.getShortId();
        try {
            deviceFamilyService.checkFamilyAssignable(login, publicId);
            deviceFamilyService.checkFamilyAssignable(login, personalId);
            deviceFamilyService.checkFamilyAssignable(login, subSharedId);
            commonTestsService.success("[devices] Public, owned personal and visible shared families assignable");
        } catch (Exception x) {
            throw new ITParseException("[devices] family assignment check failed " + x.getMessage());
        }
        expectFailure("Assign foreign personal family", ITRightException.class, "dev-family-assign-forbidden", () ->
            deviceFamilyService.checkFamilyAssignable(login, foreignPersonalId)
        );
        expectFailure("Assign not visible shared family", ITRightException.class, "dev-family-assign-forbidden", () ->
            deviceFamilyService.checkFamilyAssignable(login, foreignSharedId)
        );

        try {
            // Start from a clean state, a previous run may have left a value
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily("");
            groupsChangeServices.updateGroup(login, subGroupId, gu);
            check(groupsServices.getGroupByShortId(subGroupId).getDefaultFamily().isEmpty(), "Default family removed");

            gu.setDefaultFamily(publicId);
            groupsChangeServices.updateGroup(login, subGroupId, gu);
            check(publicId.equals(groupsServices.getGroupByShortId(subGroupId).getDefaultFamily()), "Public default family stored");

            gu.setDefaultFamily(subSharedId);
            groupsChangeServices.updateGroup(login, subGroupId, gu);
            check(subSharedId.equals(groupsServices.getGroupByShortId(subGroupId).getDefaultFamily()), "Shared default family stored");

            // Other fields untouched keep the default family
            GroupUpdateBody gn = new GroupUpdateBody();
            gn.setDescription("Sub-group created by device family tests");
            groupsChangeServices.updateGroup(login, subGroupId, gn);
            check(subSharedId.equals(groupsServices.getGroupByShortId(subGroupId).getDefaultFamily()), "Default family kept on partial update");

            gu.setDefaultFamily(personalId);
            groupsChangeServices.updateGroup(login, subGroupId, gu);
            check(personalId.equals(groupsServices.getGroupByShortId(subGroupId).getDefaultFamily()), "Owned personal default family stored");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] group default family update failed " + x.getMessage());
        }

        expectFailure("Group default family foreign personal", ITRightException.class, "groups-default-family-refused", () -> {
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily(foreignPersonalId);
            groupsChangeServices.updateGroup(login, subGroupId, gu);
        });
        expectFailure("Group default family not visible shared", ITRightException.class, "groups-default-family-refused", () -> {
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily(foreignSharedId);
            groupsChangeServices.updateGroup(login, subGroupId, gu);
        });
        expectFailure("Group default family invalid id", ITParseException.class, "groups-default-family-invalid", () -> {
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily("{\"$ne\": null}");
            groupsChangeServices.updateGroup(login, subGroupId, gu);
        });
        expectFailure("Group default family unknown", ITNotFoundException.class, "groups-default-family-unknown", () -> {
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily(unknownFamilyId);
            groupsChangeServices.updateGroup(login, subGroupId, gu);
        });
        expectFailure("Foreign group update", ITRightException.class, "groups-group-update-refused", () -> {
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily(publicId);
            groupsChangeServices.updateGroup(login, foreignGroup.getShortId(), gu);
        });
        expectFailure("Virtual group update", ITParseException.class, "groups-update-virtual-group", () -> {
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily(publicId);
            groupsChangeServices.updateGroup(login, Group.getVirutalGroup(login), gu);
        });
        expectFailure("Group creation with foreign personal default family", ITRightException.class, "groups-default-family-refused", () -> {
            GroupCreationBody gc = new GroupCreationBody();
            gc.setName("itc-test-devices-family-refused-group");
            gc.setDescription("Must not be created");
            gc.setParentId(ownedGroup.getShortId());
            gc.setDefaultFamily(foreignPersonalId);
            groupsChangeServices.createSubGroup(login, gc);
        });
        try {
            GroupUpdateBody gu = new GroupUpdateBody();
            gu.setDefaultFamily("");
            groupsChangeServices.updateGroup(login, subGroupId, gu);
            check(groupsServices.getGroupByShortId(subGroupId).getDefaultFamily().isEmpty(), "Default family removed at the end");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] group default family reset failed " + x.getMessage());
        }

        // ------------------------------------------------------------------
        // 7. Update
        commonTestsService.info("[devices] 7. Update");
        try {
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            u.setName("ITC Test Personal Renamed");
            u.setTags(new ArrayList<>(List.of("outdoor")));
            DeviceFamilyResponseItf r = deviceFamilyService.updateFamily(login, false, false, personalId, u, req);
            check("ITC Test Personal Renamed".equals(r.getName()), "Owner rename");
            check(r.getTags().size() == 1 && r.getTags().contains("outdoor"), "Owner tags replacement");
            check(r.getDataStruct().size() == 3 && r.getHierarchy().getModel().equals("th-100"), "Not provided fields unchanged");
            check(r.getVersion() == DeviceFamily.DEVICE_FAMILY_VERSION && r.getId().equals(personalId), "Id and version unchanged");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] owner update failed " + x.getMessage());
        }
        expectFailure("Update foreign family", ITRightException.class, "dev-family-update-forbidden", () -> {
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            u.setName("hijacked");
            deviceFamilyService.updateFamily(login, false, true, foreignPersonalId, u, req);
        });
        expectFailure("Owner switches to public without god admin", ITRightException.class, "dev-family-public-forbidden", () -> {
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            u.setScope(DeviceFamilyScope.PUBLIC);
            deviceFamilyService.updateFamily(login, false, true, personalId, u, req);
        });

        // Field encryption: chosen at the creation, locked afterward
        expectFailure("Encrypted boolean field", ITParseException.class, "dev-family-field-encrypt-type", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Encrypted Bool", DeviceFamilyScope.PERSONAL);
            DevFamilyField f = field("flag", DeviceFamilyFieldType.BOOLEAN, null, null);
            f.setEncrypted(true);
            b.getDataStruct().add(f);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        final String encryptedId;
        try {
            DeviceFamilyCreateBody b = validBody("ITC Test Encrypted", DeviceFamilyScope.PERSONAL);
            DevFamilyField secret = field("secret", DeviceFamilyFieldType.STRING, null, null);
            secret.setEncrypted(true);
            b.getDataStruct().add(secret);
            DeviceFamilyResponseItf r = deviceFamilyService.createFamily(login, false, false, b, req);
            encryptedId = r.getId();
            check(r.getDataStruct().stream().anyMatch(f -> f.getName().equals("secret") && f.getEncrypted())
                    && r.getDataStruct().stream().filter(f -> !f.getName().equals("secret")).noneMatch(DevFamilyField::getEncrypted),
                    "Encrypted field created");

            // Same flags with a new clear field accepted
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            ArrayList<DevFamilyField> ds = new ArrayList<>(r.getDataStruct());
            ds.add(field("rssi", DeviceFamilyFieldType.INTEGER, null, null));
            u.setDataStruct(ds);
            r = deviceFamilyService.updateFamily(login, false, false, encryptedId, u, req);
            check(r.getDataStruct().size() == 5 && r.getDataStruct().stream().anyMatch(f -> f.getName().equals("secret") && f.getEncrypted()),
                    "Encryption kept on update");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] encrypted family failed " + x.getMessage());
        }
        expectFailure("Encryption removed on update", ITParseException.class, "dev-family-field-encrypt-lock", () -> {
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            ArrayList<DevFamilyField> ds = new ArrayList<>(deviceFamilyService.getFamily(login, false, encryptedId, req).getDataStruct());
            ds.replaceAll(f -> { DevFamilyField c = f.clone(); c.setEncrypted(false); return c; });
            u.setDataStruct(ds);
            deviceFamilyService.updateFamily(login, false, false, encryptedId, u, req);
        });
        try {
            // A field added by an update can be encrypted
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            ArrayList<DevFamilyField> ds = new ArrayList<>(deviceFamilyService.getFamily(login, false, encryptedId, req).getDataStruct());
            DevFamilyField f = field("late", DeviceFamilyFieldType.STRING, null, null);
            f.setEncrypted(true);
            ds.add(f);
            u.setDataStruct(ds);
            DeviceFamilyResponseItf r = deviceFamilyService.updateFamily(login, false, false, encryptedId, u, req);
            check(r.getDataStruct().stream().anyMatch(x -> x.getName().equals("late") && x.getEncrypted()), "Encrypted field added on update");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] encrypted field addition failed " + x.getMessage());
        }
        try {
            // Removed so the search counts are not impacted
            deviceFamilyService.deleteFamily(login, false, encryptedId, req);
            commonTestsService.success("[devices] Encrypted family removed");
        } catch (Exception x) {
            throw new ITParseException("[devices] encrypted family deletion failed " + x.getMessage());
        }

        // Device characteristics: the unit gives the characteristic (battery, position), numeric, not encrypted
        expectFailure("Device characteristic with a non characteristic unit", ITParseException.class, "dev-family-field-char-unit", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Characteristic Unit", DeviceFamilyScope.PERSONAL);
            b.getDataStruct().getFirst().setIsDeviceCharacteristic(true);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Two battery voltage characteristics", ITParseException.class, "dev-family-field-char-dup", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Characteristic Dup", DeviceFamilyScope.PERSONAL);
            DevFamilyField v1 = field("vbat1", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.MILLI_VOLT, null);
            v1.setIsDeviceCharacteristic(true);
            DevFamilyField v2 = field("vbat2", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.VOLT, null);
            v2.setIsDeviceCharacteristic(true);
            b.getDataStruct().add(v1);
            b.getDataStruct().add(v2);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Latitude without longitude characteristic", ITParseException.class, "dev-family-field-char-position", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Characteristic Position", DeviceFamilyScope.PERSONAL);
            DevFamilyField lat = field("lat", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE, null);
            lat.setIsDeviceCharacteristic(true);
            b.getDataStruct().add(lat);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        try {
            DeviceFamilyCreateBody b = validBody("ITC Test Characteristic", DeviceFamilyScope.PERSONAL);
            DevFamilyField vbat = field("vbat", DeviceFamilyFieldType.INTEGER, DeviceFamilyFieldUnit.MILLI_VOLT, DeviceFamilyAggregation.MIN);
            vbat.setIsDeviceCharacteristic(true);
            b.getDataStruct().add(vbat);
            DeviceFamilyResponseItf r = deviceFamilyService.createFamily(login, false, false, b, req);
            check(r.getDataStruct().stream().filter(DevFamilyField::getIsDeviceCharacteristic).map(DevFamilyField::getName).toList().equals(List.of("vbat")),
                    "Battery voltage characteristic created");

            // Position fields can be added later, the characteristic flag of a field can be changed
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            ArrayList<DevFamilyField> ds = new ArrayList<>(r.getDataStruct());
            DevFamilyField lat = field("lat", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LATITUDE, DeviceFamilyAggregation.LAST);
            lat.setIsDeviceCharacteristic(true);
            DevFamilyField lng = field("lng", DeviceFamilyFieldType.DOUBLE, DeviceFamilyFieldUnit.LONGITUDE, DeviceFamilyAggregation.LAST);
            lng.setIsDeviceCharacteristic(true);
            ds.add(lat);
            ds.add(lng);
            u.setDataStruct(ds);
            r = deviceFamilyService.updateFamily(login, false, false, r.getId(), u, req);
            check(r.getDataStruct().stream().filter(DevFamilyField::getIsDeviceCharacteristic).count() == 3, "Position characteristics added on update");

            deviceFamilyService.deleteFamily(login, false, r.getId(), req);
            commonTestsService.success("[devices] Characteristic family removed");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] characteristic family failed " + x.getMessage());
        }

        // Device defaults: battery, dynamic location, encryption flag, attributes
        expectFailure("Negative battery capacity", ITParseException.class, "dev-family-bat-capa-invalid", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Defaults Capacity", DeviceFamilyScope.PERSONAL);
            b.setBatteryCapacity(-1);
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Fixed offset timezone", ITParseException.class, "dev-family-timezone-invalid", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Defaults Timezone", DeviceFamilyScope.PERSONAL);
            b.setTimezone("+02:00");
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        expectFailure("Duplicated attribute type", ITParseException.class, "dev-family-attr-type-dup", () -> {
            DeviceFamilyCreateBody b = validBody("ITC Test Defaults Attributes", DeviceFamilyScope.PERSONAL);
            b.setAttributes(new ArrayList<>(List.of(
                    DevAttribute.newDevAttribute("site", "building", "B1"),
                    DevAttribute.newDevAttribute("site", "floor", "3"))));
            deviceFamilyService.createFamily(login, false, false, b, req);
        });
        try {
            DeviceFamilyCreateBody b = validBody("ITC Test Defaults", DeviceFamilyScope.PERSONAL);
            b.setBatteryType(DeviceBatType.LITHIUM_ION_3V6);
            b.setBatteryCapacity(2600);
            b.setBatteryLowLevel(3300);
            b.setDynamicLocation(true);
            b.setDataEncrypted(true);
            b.setAttributes(new ArrayList<>(List.of(DevAttribute.newDevAttribute(" site ", "building", " B1 "))));
            b.setTimezone(" Europe/Paris ");
            DeviceFamilyResponseItf r = deviceFamilyService.createFamily(login, false, false, b, req);
            check("Europe/Paris".equals(r.getTimezone()), "Device timezone created");
            check(r.getBatteryType() == DeviceBatType.LITHIUM_ION_3V6 && r.getBatteryCapacity() == 2600 && r.getBatteryLowLevel() == 3300
                    && r.isDynamicLocation() && r.isDataEncrypted(), "Device defaults created");
            check(r.getAttributes().size() == 1 && r.getAttributes().getFirst().getType().equals("site")
                    && r.getAttributes().getFirst().getParams().getFirst().getValues().getFirst().equals("B1"), "Family attributes normalized");

            // Partial update: provided values only
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            u.setBatteryCapacity(1200);
            u.setDynamicLocation(false);
            r = deviceFamilyService.updateFamily(login, false, false, r.getId(), u, req);
            check(r.getBatteryCapacity() == 1200 && !r.isDynamicLocation() && r.getBatteryLowLevel() == 3300
                    && r.isDataEncrypted() && r.getAttributes().size() == 1, "Device defaults partial update");
            check("Europe/Paris".equals(r.getTimezone()), "Device timezone kept on partial update");
            u = new DeviceFamilyUpdateBody();
            u.setAttributes(new ArrayList<>());
            r = deviceFamilyService.updateFamily(login, false, false, r.getId(), u, req);
            check(r.getAttributes().isEmpty(), "Family attributes removed");

            // Defaults copied into a device
            Device dev = Device.newDevice(login);
            dev.applyFamily(deviceFamilyCache.getFamily(r.getId()));
            check(r.getId().equals(dev.getFamilyId()) && dev.getBatteryCapacity() == 1200 && dev.getBatteryType() == DeviceBatType.LITHIUM_ION_3V6
                    && dev.isDataEncrypted() && !dev.isDynamicLocation() && "Europe/Paris".equals(dev.getTimezone()), "Device defaults applied to a device");

            deviceFamilyService.deleteFamily(login, false, r.getId(), req);
            commonTestsService.success("[devices] Defaults family removed");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] device defaults family failed " + x.getMessage());
        }
        expectFailure("Owner adds a foreign group", ITRightException.class, "dev-family-group-forbidden", () -> {
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            u.setSharedWith(new ArrayList<>(List.of(ownedGroup.getShortId(), foreignGroup.getShortId())));
            deviceFamilyService.updateFamily(login, false, true, sharedId, u, req);
        });
        try {
            DeviceFamilyUpdateBody u = new DeviceFamilyUpdateBody();
            u.setDescription("updated by god admin");
            DeviceFamilyResponseItf r = deviceFamilyService.updateFamily(login, true, false, foreignPersonalId, u, req);
            check(TEST_FOREIGN_OWNER.equals(r.getOwner()), "God admin update keeps the owner");
            u = new DeviceFamilyUpdateBody();
            u.setScope(DeviceFamilyScope.PERSONAL);
            r = deviceFamilyService.updateFamily(login, false, false, sharedId, u, req);
            check(r.getScope() == DeviceFamilyScope.PERSONAL && r.getSharedWith().isEmpty(), "Owner unshares a family");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] god admin update failed " + x.getMessage());
        }

        // ------------------------------------------------------------------
        // 8. Search and hierarchy navigation
        commonTestsService.info("[devices] 8. Search and hierarchy");
        try {
            List<String> vendors = deviceFamilyService.getHierarchyValues(login, false, DeviceFamilyFilter.HierarchyLevel.VENDOR, null, null, null, req);
            check(vendors.contains(TEST_VENDOR), "Vendor list");
            List<String> types = deviceFamilyService.getHierarchyValues(login, false, DeviceFamilyFilter.HierarchyLevel.TYPE, "ITC-TEST-VENDOR", null, null, req);
            check(types.size() == 3 && types.contains("humidity") && types.contains("temperature") && types.contains("subshared"), "Type list for a vendor");
            List<String> models = deviceFamilyService.getHierarchyValues(login, false, DeviceFamilyFilter.HierarchyLevel.MODEL, TEST_VENDOR, "temperature", null, req);
            check(models.size() == 2 && models.contains("pub-200") && models.contains("th-100"), "Model list for vendor and type");
            List<String> versions = deviceFamilyService.getHierarchyValues(login, false, DeviceFamilyFilter.HierarchyLevel.VERSION, TEST_VENDOR, null, "pub-200", req);
            check(versions.size() == 1 && versions.contains("v2"), "Version list for vendor and model");

            DeviceFamilySearchBody s = new DeviceFamilySearchBody();
            s.setVendor(TEST_VENDOR);
            s.setModel("PUB-200");
            DeviceFamilyListResponseItf l = deviceFamilyService.searchFamilies(login, false, s, req);
            check(l.getTotal() == 1 && l.getFamilies().getFirst().getId().equals(publicId), "Search by vendor and model");

            s = new DeviceFamilySearchBody();
            s.setTags(new ArrayList<>(List.of("ITC-TEST", "indoor")));
            l = deviceFamilyService.searchFamilies(login, false, s, req);
            check(l.getTotal() == 2, "Search by tags (all required)");

            s = new DeviceFamilySearchBody();
            s.setName("renamed");
            l = deviceFamilyService.searchFamilies(login, false, s, req);
            check(l.getTotal() == 1 && l.getFamilies().getFirst().getId().equals(personalId), "Search by name");

            s = new DeviceFamilySearchBody();
            s.setVendor(TEST_VENDOR);
            s.setSize(1);
            s.setPage(1);
            l = deviceFamilyService.searchFamilies(login, false, s, req);
            check(l.getTotal() == 4 && l.getFamilies().size() == 1, "Search pagination");

            s = new DeviceFamilySearchBody();
            s.setVendor("itc-test-vendor-not-existing");
            l = deviceFamilyService.searchFamilies(login, false, s, req);
            check(l.getTotal() == 0 && l.getFamilies().isEmpty(), "Search without result");

            // Tag list, only the tags of the accessible families
            List<String> tags = deviceFamilyService.getTags(login, false, "ITC", null, null, null, req);
            check(tags.contains("itc-test") && tags.contains("itc-sub-tag") && !tags.contains("itc-secret-tag"), "Accessible tag list");
            tags = deviceFamilyService.getTags(login, false, "itc-s", null, null, null, req);
            check(tags.size() == 1 && tags.contains("itc-sub-tag"), "Tag list by prefix");
            tags = deviceFamilyService.getTags(login, false, null, TEST_VENDOR, null, "pub-200", req);
            check(tags.size() == 2 && tags.contains("indoor") && tags.contains("itc-test"), "Tag list restricted to a model");
            tags = deviceFamilyService.getTags(login, true, "itc-se", null, null, null, req);
            check(tags.contains("itc-secret-tag"), "God admin tag list");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] search tests failed " + x.getMessage());
        }

        expectFailure("Regex in tag prefix", ITParseException.class, "dev-family-tag-invalid", () ->
            deviceFamilyService.getTags(login, false, ".*", null, null, null, req)
        );
        expectFailure("NoSQL injection in tag prefix", ITHackerException.class, "dev-family-suspicious-input", () ->
            deviceFamilyService.getTags(login, false, "{\"$ne\": null}", null, null, null, req)
        );

        // ------------------------------------------------------------------
        // 9. Deletion
        commonTestsService.info("[devices] 9. Deletion");
        expectFailure("Delete foreign family", ITRightException.class, "dev-family-delete-forbidden", () ->
            deviceFamilyService.deleteFamily(login, false, foreignSharedId, req)
        );
        try {
            deviceFamilyService.deleteFamily(login, false, personalId, req);
            commonTestsService.success("[devices] Owner deleted the personal family");
            deviceFamilyService.deleteFamily(login, true, foreignSharedId, req);
            commonTestsService.success("[devices] God admin deleted a foreign family");
        } catch (Exception x) {
            throw new ITParseException("[devices] deletion failed " + x.getMessage());
        }
        expectFailure("Read deleted family", ITNotFoundException.class, "dev-family-not-found", () ->
            deviceFamilyService.getFamily(login, false, personalId, req)
        );

        commonTestsService.success("[devices] Device family tests passed");

        runDeviceTests(login, req, ownedGroup, foreignGroup, subGroup);
        runCreatedMetricTests(login, ownedGroup);
    }

    /**
     * Created devices metric: a creation from a frame increments the counter of its protocol, a device already
     * created (in parallel) is returned without being counted again
     * @param login - test user
     * @param ownedGroup - group of the test device
     * @throws ITParseException - on test failure
     */
    protected void runCreatedMetricTests(String login, Group ownedGroup) throws ITParseException {
        commonTestsService.info("[devices] Created devices metric");
        final String protocol = "itc-test-protocol";
        final String devEui = "itc0test0metric01";
        long before = (long) devicesNwkCache.getDevicesCreatedCounter(protocol).count();
        long totalBefore = devicesNwkCache.getDevicesCreated();

        Device d = Device.newDevice(login);
        d.setName(TEST_DEVICE_PREFIX + "metric");
        d.setDevState(DeviceState.OPEN);
        d.addOneCommunicationId("LoRa", "deveui", devEui);
        d.getAssociatedGroups().add(DevGroupAssociated.newGroupAssociated(ownedGroup.getShortId()));
        Device created = devicesNwkCache.createDevice(d, "LoRa", "deveui", devEui, protocol);
        if ( created == null || created.getId() == null ) throw new ITParseException("[devices] metric test device not created");

        // Same communication id: the existing device is returned, not counted
        Device again = Device.newDevice(login);
        again.setName(TEST_DEVICE_PREFIX + "metric-again");
        Device second = devicesNwkCache.createDevice(again, "LoRa", "deveui", devEui, protocol);
        if ( second == null || !created.getId().equals(second.getId()) ) {
            throw new ITParseException("[devices] parallel creation did not return the existing device");
        }

        long after = (long) devicesNwkCache.getDevicesCreatedCounter(protocol).count();
        if ( after != before + 1 || devicesNwkCache.getDevicesCreated() != totalBefore + 1 ) {
            throw new ITParseException("[devices] created devices metric is " + after + ", expected " + (before + 1));
        }
        // Exposed to Prometheus with the protocol tag
        Counter c = meterRegistry.find("devices_service_created").tag("protocol", protocol).counter();
        if ( c == null || (long) c.count() != after ) throw new ITParseException("[devices] created devices metric not registered");
        commonTestsService.success("[devices] Created devices metric incremented once per created device");
        cleanDevices();
    }

    // ================================================================================================================
    // Device management tests
    // ================================================================================================================

    /**
     * Remove the devices created by previous executions
     */
    protected void cleanDevices() {
        DeviceFilter f = new DeviceFilter(true, null, TEST_DEVICE_PREFIX, null, null, null, null, null, true);
        for ( Device d : devicesRepository.searchDevices(f, 0, 500) ) {
            if ( d.getName() == null || !d.getName().startsWith(TEST_DEVICE_PREFIX) ) continue;
            devicesHistoryRepository.deleteAll(devicesHistoryRepository.findDeviceHistoriesByDevId(d.getId()));
            devicesRepository.delete(d);
            deviceCache.flushDevice(d.getId());
            devicesNwkCache.flushDevice(d.getId());
        }
    }

    /**
     * Create a test device directly in the database
     */
    protected Device testDevice(String name, String owner, String groupId, DeviceState state) {
        Device d = Device.newDevice(owner);
        d.setName(TEST_DEVICE_PREFIX + name);
        d.setDevState(state);
        d.getAssociatedGroups().add(DevGroupAssociated.newGroupAssociated(groupId));
        return devicesRepository.save(d);
    }

    protected static DevAttribute testAttribute(String type, String... kv) {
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

    protected static String attributeValue(List<DevAttribute> attrs, String key) {
        for ( DevAttribute a : attrs ) {
            for ( KeyValues kv : a.getParams() ) {
                if ( kv.getKey().equals(key) && !kv.getValues().isEmpty() ) return kv.getValues().getFirst();
            }
        }
        return null;
    }

    /**
     * Ids of the devices of a group list with a sort, in the returned order
     * @param groupId - group shortId
     * @param sort - sort value
     * @param order - order value, null for the default
     * @return the ids
     * @throws Exception - when the list fails
     */
    private List<String> groupIds(String groupId, String sort, String order) throws Exception {
        return deviceManagementService.getGroupDevices(UsersTestsService.testNormalUserLogin, false, groupId, 0, 0, false, sort, order, null)
                .getDevices().stream().map(DeviceListElementResponseItf::getId).toList();
    }

    protected static boolean listContains(DeviceListResponseItf l, String id) {
        return l.getDevices().stream().anyMatch(e -> e.getId().equals(id));
    }

    protected static DeviceListElementResponseItf listEntry(DeviceListResponseItf l, String id) {
        return l.getDevices().stream().filter(e -> e.getId().equals(id)).findFirst().orElse(null);
    }

    /**
     * Run the device management functional tests
     * @throws ITParseException - on the first test failure
     */
    protected void runDeviceTests(String login, HttpServletRequest req, Group ownedGroup, Group foreignGroup, Group subGroup)
            throws ITParseException {

        commonTestsService.info("[devices] 10. Device management");
        cleanDevices();
        final String owned = ownedGroup.getShortId();
        final String foreign = foreignGroup.getShortId();
        final String sub = subGroup.getShortId();

        // Devices: two in the owned group, a master device in a foreign group with one instance in the owned group
        // and one in the sub-group, one foreign device
        Device alpha = testDevice("alpha", login, owned, DeviceState.OPEN);
        alpha.setCustomerId("ITC-CUST-0001");
        alpha.setTags(new ArrayList<>(List.of("itc-tag")));
        alpha.setDynamicLocation(true);
        alpha.setAttributes(new ArrayList<>(List.of(testAttribute("site", "clear_site", "paris", "building", "A", "hide_code", "1234"))));
        alpha.setCommunicationIds(new ArrayList<>(List.of(testAttribute("lorawan", "deveui", "ITCDEVEUI00000001"))));
        alpha = devicesRepository.save(alpha);
        final String alphaId = alpha.getId();
        final String betaId = testDevice("beta", login, owned, DeviceState.STORED).getId();
        final String masterId = testDevice("master", TEST_FOREIGN_OWNER, foreign, DeviceState.OPEN).getId();
        Device i1 = testDevice("instance-1", login, owned, DeviceState.OPEN);
        i1.setInstanceOfId(masterId);
        devicesRepository.save(i1);
        Device i2 = testDevice("instance-2", login, sub, DeviceState.OPEN);
        i2.setInstanceOfId(masterId);
        devicesRepository.save(i2);
        Device foreignDevice = testDevice("foreign", TEST_FOREIGN_OWNER, foreign, DeviceState.OPEN);
        foreignDevice.setCommunicationIds(new ArrayList<>(List.of(testAttribute("lorawan", "deveui", "ITCDEVEUI00000002"))));
        final String foreignId = devicesRepository.save(foreignDevice).getId();

        // ---- Group list rights: device read role required (the test user only has device admin)
        expectFailure("Group list without device read role", ITRightException.class, "dev-device-group-forbidden", () ->
            deviceManagementService.getGroupDevices(login, false, owned, 0, 0, false, null, null, req)
        );
        try {
            User u = userCache.getUser(login);
            u.addRole(UsersRolesCache.StandardRoles.ROLE_DEVICE_READ);
            userCache.saveUser(u);
        } catch (ITNotFoundException x) {
            throw new ITParseException("[devices] test user not found");
        }
        expectFailure("Foreign group list", ITRightException.class, "dev-device-group-forbidden", () ->
            deviceManagementService.getGroupDevices(login, false, foreign, 0, 0, false, null, null, req)
        );
        expectFailure("Unknown group list", ITNotFoundException.class, "dev-device-group-not-found", () ->
            deviceManagementService.getGroupDevices(login, false, "itc-unknown-group-0000", 0, 0, false, null, null, req)
        );
        expectFailure("Invalid group id", ITParseException.class, "dev-device-group-invalid", () ->
            deviceManagementService.getGroupDevices(login, false, "{\"$ne\":1}", 0, 0, false, null, null, req)
        );

        try {
            // ---- Group list, instances collapsed into the master device
            DeviceListResponseItf l = deviceManagementService.getGroupDevices(login, false, owned, 0, 0, false, null, null, req);
            check(l.getTotal() == 3 && listContains(l, alphaId) && listContains(l, betaId) && listContains(l, masterId), "Group list with master device instead of instance");
            check(!listContains(l, i1.getId()) && !listContains(l, foreignId), "Instance and foreign device not listed");
            DeviceListElementResponseItf m = listEntry(l, masterId);
            check(m.getRoles().size() == 1 && m.getRoles().contains(DeviceRole.READ) && m.getMatchingInstances() == 1, "Master device read only through its instance");
            DeviceListElementResponseItf a = listEntry(l, alphaId);
            check(a.getRoles().contains(DeviceRole.ADMIN) && a.getRoles().contains(DeviceRole.READ) && !a.getRoles().contains(DeviceRole.WRITE), "Device roles in list");
            check(a.getAssociatedGroups().size() == 1 && a.getAssociatedGroups().getFirst().getGroupId().equals(owned), "Associated groups in list");

            l = deviceManagementService.getGroupDevices(login, false, owned, 0, 0, true, null, null, req);
            check(l.getTotal() == 3 && listEntry(l, masterId).getMatchingInstances() == 2, "Sub-groups: master device listed once");
            l = deviceManagementService.getGroupDevices(login, false, owned, 0, 2, false, null, null, req);
            check(l.getTotal() == 3 && l.getDevices().size() == 2 && l.getSize() == 2, "Group list pagination");
            l = deviceManagementService.getGroupDevices(login, false, owned, 1, 2, false, null, null, req);

            // ---- Light name list of a group: same content as the group list, sorted by name, limited
            DeviceListResponseItf full = deviceManagementService.getGroupDevices(login, false, owned, 0, 0, false, null, null, req);
            DeviceNameListResponseItf names = deviceManagementService.getGroupDeviceNames(login, false, owned, 1, null, null, req);
            check(names.getTotal() == full.getTotal() && names.getDevices().size() == 1, "Name list limited with the total of the group");
            names = deviceManagementService.getGroupDeviceNames(login, false, owned, 100, null, null, req);
            check(names.getDevices().size() == full.getDevices().size(), "Name list complete with a large max");
            boolean sorted = true;
            for ( int k = 1 ; k < names.getDevices().size() ; k++ ) {
                if ( names.getDevices().get(k - 1).getName().compareTo(names.getDevices().get(k).getName()) > 0 ) sorted = false;
            }
            check(sorted, "Name list sorted by name");
            check(names.getDevices().stream().map(DeviceNameResponseItf::getId).toList()
                    .equals(full.getDevices().stream().map(DeviceListElementResponseItf::getId).toList()), "Name list ids match the group list");
            check(names.getDevices().stream().anyMatch(n -> n.getId().equals(masterId) && n.getName().equals(TEST_DEVICE_PREFIX + "master"))
                    && names.getDevices().stream().noneMatch(n -> n.getName().endsWith("instance-1")), "Name list: instance replaced by its master device name");

            // ---- Sorts: values of the displayed device (master device for an instance), missing values at the end
            Map<String, Object[]> saved = new HashMap<>();
            Object[][] values = {
                    { alphaId, 3_000L, 3600, "2.0" },
                    { betaId, 0L, 0, null },
                    { masterId, 5_000L, 3000, "1.0" },
                    { i1.getId(), 9_999L, 4200, "9.9" }      // ignored, the master values are used
            };
            for ( Object[] v : values ) {
                Device dv = devicesRepository.findOneDeviceById((String) v[0]);
                saved.put(dv.getId(), new Object[]{ dv.getLastSeenDateMs(), dv.getBatteryLevel(), dv.getFirmwareVersion() });
                dv.setLastSeenDateMs((Long) v[1]);
                dv.setBatteryLevel((Integer) v[2]);
                dv.setFirmwareVersion((String) v[3]);
                devicesRepository.save(dv);
                deviceCache.flushDevice(dv.getId());
            }
            try {
                check(groupIds(owned, "lastSeen", null).equals(List.of(masterId, alphaId, betaId)), "Sort lastSeen, most recent first by default");
                check(groupIds(owned, "lastSeen", "asc").equals(List.of(alphaId, masterId, betaId)), "Sort lastSeen asc, never seen at the end");
                check(groupIds(owned, "batteryLevel", null).equals(List.of(masterId, alphaId, betaId)), "Sort batteryLevel, unknown at the end");
                check(groupIds(owned, "firmwareVersion", "desc").equals(List.of(alphaId, masterId, betaId)), "Sort firmwareVersion desc, missing at the end");
                check(groupIds(owned, "name", null).equals(List.of(alphaId, betaId, masterId)), "Sort by name");
                DeviceNameListResponseItf ln = deviceManagementService.getGroupDeviceNames(login, false, owned, 1, "lastSeen", null, req);
                check(ln.getDevices().size() == 1 && ln.getDevices().getFirst().getId().equals(masterId), "Name list sorted by lastSeen");
                DeviceSearchBody sbs = new DeviceSearchBody();
                sbs.setGroupId(owned);
                sbs.setSort("batteryLevel");
                sbs.setOrder("DESC");
                check(deviceManagementService.searchDevices(login, false, sbs, req).getDevices().stream()
                        .map(DeviceListElementResponseItf::getId).toList().equals(List.of(alphaId, masterId, betaId)), "Search sorted by batteryLevel desc");

                // List elements carry the communication ids, the location and the firmware version
                DeviceListElementResponseItf ea = listEntry(deviceManagementService.getGroupDevices(login, false, owned, 0, 0, false, null, null, req), alphaId);
                check("2.0".equals(ea.getFirmwareVersion()) && ea.getLocation() != null
                        && ea.getCommunicationIds().stream().anyMatch(c -> c.getParams().stream().anyMatch(k -> k.getValues().contains("ITCDEVEUI00000001"))),
                        "List element with communication ids, location and firmware version");
            } finally {
                for ( Map.Entry<String, Object[]> e : saved.entrySet() ) {
                    Device dv = devicesRepository.findOneDeviceById(e.getKey());
                    dv.setLastSeenDateMs((Long) e.getValue()[0]);
                    dv.setBatteryLevel((Integer) e.getValue()[1]);
                    dv.setFirmwareVersion((String) e.getValue()[2]);
                    devicesRepository.save(dv);
                    deviceCache.flushDevice(dv.getId());
                }
            }
            check(l.getDevices().size() == 1, "Group list second page");

            // ---- Cross-group search
            DeviceSearchBody s = new DeviceSearchBody();
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(listContains(l, alphaId) && listContains(l, betaId) && listContains(l, masterId) && !listContains(l, foreignId), "Search in all accessible groups");
            s.setName("ALPHA");
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(l.getTotal() == 1 && listContains(l, alphaId), "Search by name");
            s = new DeviceSearchBody();
            s.setAnyId("ITC-CUST-0001");
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(l.getTotal() == 1 && listContains(l, alphaId), "Search by customer id");
            s.setAnyId("ITCDEVEUI00000001");
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(l.getTotal() == 1 && listContains(l, alphaId), "Search by communication id");
            s.setAnyId("ITCDEVEUI00000002");
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(l.getTotal() == 0, "Search does not return foreign devices");
            s = new DeviceSearchBody();
            s.setAttributeKey("clear_site");
            s.setAttributeValue("paris");
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(l.getTotal() == 1 && listContains(l, alphaId), "Search by clear attribute");
            s = new DeviceSearchBody();
            s.setStates(new ArrayList<>(List.of(DeviceState.STORED)));
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(listContains(l, betaId) && !listContains(l, alphaId), "Search by state");
            s = new DeviceSearchBody();
            s.setTags(new ArrayList<>(List.of("itc-tag")));
            l = deviceManagementService.searchDevices(login, false, s, req);
            check(l.getTotal() == 1 && listContains(l, alphaId), "Search by tag");
            s = new DeviceSearchBody();
            s.setName(TEST_DEVICE_PREFIX);
            l = deviceManagementService.searchDevices(login, true, s, req);
            check(listContains(l, foreignId), "God admin search sees every device");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            log.error("[devices] device list tests failed", x);
            throw new ITParseException("[devices] device list tests failed " + x.getMessage());
        }
        expectFailure("Search in a foreign group", ITRightException.class, "dev-device-group-forbidden", () -> {
            DeviceSearchBody s = new DeviceSearchBody();
            s.setGroupId(foreign);
            deviceManagementService.searchDevices(login, false, s, req);
        });
        expectFailure("NoSQL injection in search", ITHackerException.class, "dev-device-suspicious-input", () -> {
            DeviceSearchBody s = new DeviceSearchBody();
            s.setName("{\"$where\": \"1\"}");
            deviceManagementService.searchDevices(login, false, s, req);
        });
        expectFailure("Attribute value without key", ITParseException.class, "dev-device-search-invalid", () -> {
            DeviceSearchBody s = new DeviceSearchBody();
            s.setAttributeValue("paris");
            deviceManagementService.searchDevices(login, false, s, req);
        });
        expectFailure("Search page too large", ITParseException.class, "dev-device-size-invalid", () -> {
            DeviceSearchBody s = new DeviceSearchBody();
            s.setSize(devicesConfig.getDevicesDeviceSearchMaxPageSize() + 1);
            deviceManagementService.searchDevices(login, false, s, req);
        });

        // ---- Detail
        expectFailure("Read a foreign device", ITRightException.class, "dev-device-forbidden", () ->
            deviceManagementService.getDevice(login, false, foreignId, req)
        );
        expectFailure("Read an unknown device", ITNotFoundException.class, "dev-device-not-found", () ->
            deviceManagementService.getDevice(login, false, "0123456789abcdef01234567", req)
        );
        expectFailure("Read with an invalid id", ITParseException.class, "dev-device-invalid-id", () ->
            deviceManagementService.getDevice(login, false, "../etc/passwd", req)
        );
        try {
            DeviceResponseItf r = deviceManagementService.getDevice(login, false, masterId, req);
            check(r.getRoles().size() == 1 && r.getRoles().contains(DeviceRole.READ) && r.getAssociatedGroups().isEmpty(), "Master device readable through its instance, foreign group hidden");
            r = deviceManagementService.getDevice(login, false, alphaId, req);
            check("1234".equals(attributeValue(r.getAttributes(), "hide_code")) == false
                    && Device.HIDDEN_ATTRIBUTE_VALUE.equals(attributeValue(r.getAttributes(), "hide_code"))
                    && "A".equals(attributeValue(r.getAttributes(), "building")), "Hidden attribute obfuscated without write role");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] device read tests failed " + x.getMessage());
        }

        // ---- Update
        DeviceFamilyResponseItf family;
        DeviceFamily foreignFamily = DeviceFamily.newDeviceFamily(TEST_FOREIGN_OWNER, DeviceFamilyScope.PERSONAL, Now.NowUtcMs());
        foreignFamily.setName("ITC Test Foreign Device Family");
        foreignFamily.setDecoder(DevFamilyDecoder.newDecoder(DeviceFamilyDecoderType.OBJECT));
        final String foreignFamilyId = deviceFamilyRepository.save(foreignFamily).getId();
        try {
            family = deviceFamilyService.createFamily(login, false, false, validBody("ITC Test Device Family", DeviceFamilyScope.PERSONAL), req);
        } catch (Exception x) {
            throw new ITParseException("[devices] family creation for device tests failed " + x.getMessage());
        }
        expectFailure("Update without device admin role", ITRightException.class, "dev-device-admin-required", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setName("hacked");
            deviceManagementService.updateDevice(login, false, masterId, b, req);
        });
        expectFailure("Update with script in icon", ITHackerException.class, "dev-device-suspicious-input", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setIcon("<script>alert(1)</script>");
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Update with an invalid icon", ITParseException.class, "dev-device-icon-invalid", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setIcon("bad icon\"");
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Update with an empty name", ITParseException.class, "dev-device-name-required", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setName("  ");
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Static location on a dynamic device", ITParseException.class, "dev-device-location-dynamic", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            DeviceLocationBody lb = new DeviceLocationBody();
            lb.setLatitude(48.85);
            lb.setLongitude(2.35);
            b.setLocation(lb);
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Invalid location", ITParseException.class, "dev-device-location-invalid", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setDynamicLocation(false);
            DeviceLocationBody lb = new DeviceLocationBody();
            lb.setLatitude(120);
            lb.setLongitude(2.35);
            b.setLocation(lb);
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Unknown sort", ITParseException.class, "dev-device-sort-invalid", () ->
            deviceManagementService.getGroupDevices(login, false, owned, 0, 0, false, "battery", null, req)
        );
        expectFailure("Unknown order", ITParseException.class, "dev-device-order-invalid", () ->
            deviceManagementService.getGroupDeviceNames(login, false, owned, 10, "name", "up", req)
        );
        expectFailure("Name list without max", ITParseException.class, "dev-device-max-invalid", () ->
            deviceManagementService.getGroupDeviceNames(login, false, owned, 0, null, null, req)
        );
        expectFailure("Name list over max", ITParseException.class, "dev-device-max-invalid", () ->
            deviceManagementService.getGroupDeviceNames(login, false, owned, devicesConfig.getDevicesDeviceNamesMaxSize() + 1, null, null, req)
        );
        expectFailure("Name list of a foreign group", ITRightException.class, "dev-device-group-forbidden", () ->
            deviceManagementService.getGroupDeviceNames(login, false, foreign, 10, null, null, req)
        );
        expectFailure("Script in location referential", ITHackerException.class, "dev-device-suspicious-input", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setDynamicLocation(false);
            DeviceLocationBody lb = new DeviceLocationBody();
            lb.setLatitude(48.85);
            lb.setLongitude(2.35);
            lb.setReferential("<script>alert(1)</script>");
            b.setLocation(lb);
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Encrypted marker in referential", ITParseException.class, "dev-device-referential-invalid", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setDynamicLocation(false);
            DeviceLocationBody lb = new DeviceLocationBody();
            lb.setLatitude(48.85);
            lb.setLongitude(2.35);
            lb.setReferential(Device.ENCRYPTED_ATTRIBUTE_PREFIX + "abcd");
            b.setLocation(lb);
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Invalid location floor", ITParseException.class, "dev-device-floor-invalid", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setDynamicLocation(false);
            DeviceLocationBody lb = new DeviceLocationBody();
            lb.setLatitude(48.85);
            lb.setLongitude(2.35);
            lb.setFloor("x".repeat(65));
            b.setLocation(lb);
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Foreign family", ITRightException.class, "dev-family-assign-forbidden", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setFamilyId(foreignFamilyId);
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Foreign billing group", ITRightException.class, "dev-device-billing-forbidden", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setBillingGroupId(foreign);
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Communication id used by another device", ITParseException.class, "dev-device-comid-used", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setCommunicationIds(new ArrayList<>(List.of(testAttribute("lorawan", "deveui", "ITCDEVEUI00000002"))));
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Encrypted marker in attribute", ITParseException.class, "dev-device-attr-value-invalid", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setAttributes(new ArrayList<>(List.of(testAttribute("site", "building", Device.ENCRYPTED_ATTRIBUTE_PREFIX + "abcd"))));
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        expectFailure("Invalid timezone", ITParseException.class, "dev-device-timezone-invalid", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setTimezone("Mars/Olympus");
            deviceManagementService.updateDevice(login, false, alphaId, b, req);
        });
        try {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setName(TEST_DEVICE_PREFIX + "alpha-renamed");
            b.setIcon("thermometer");
            b.setFamilyId(family.getId());
            b.setBillingGroupId(owned);
            b.setFirmwareVersion("1.2.3");
            b.setBatteryType(DeviceBatType.LITHIUM_ION_3V6);
            b.setBatteryCapacity(2600);
            b.setTimezone("Europe/Paris");
            b.setDynamicLocation(false);
            DeviceLocationBody lb = new DeviceLocationBody();
            lb.setLatitude(48.8566);
            lb.setLongitude(2.3522);
            lb.setAltitude(35);
            lb.setAccuracy(10);
            lb.setFloor(" 2nd floor ");
            lb.setReferential("Building A");
            b.setLocation(lb);
            b.setCommunicationIds(new ArrayList<>(List.of(testAttribute("lorawan", "deveui", "ITCDEVEUI00000003"))));
            // The hidden value has not been seen by the requester, the obfuscated value keeps the stored one
            b.setAttributes(new ArrayList<>(List.of(testAttribute("site", "clear_site", "lyon", "building", "B", "hide_code", Device.HIDDEN_ATTRIBUTE_VALUE))));
            DeviceResponseItf r = deviceManagementService.updateDevice(login, false, alphaId, b, req);
            check(r.getName().equals(TEST_DEVICE_PREFIX + "alpha-renamed") && r.getFamilyId().equals(family.getId())
                    && "ITC Test Device Family".equals(r.getFamilyName()), "Device update name and family (with family name)");
            check(owned.equals(r.getBillingGroupId()) && r.getBillingGroupName() != null && !r.getBillingGroupName().isEmpty(), "Billing group set");
            check(!r.isDynamicLocation() && Math.abs(r.getLocation().getLatitude() - 48.8566) < 0.0001, "Static location set");
            check("2nd floor".equals(r.getLocation().getFloor()) && "Building A".equals(r.getLocation().getReferential())
                    && r.getLocation().getAccuracy() == 10 && Math.abs(r.getLocation().getAltitude() - 35) < 0.01, "Location floor, referential, altitude and accuracy set");
            check(r.getBatteryCapacity() == 2600 && r.getBatteryType() == DeviceBatType.LITHIUM_ION_3V6 && "Europe/Paris".equals(r.getTimezone()), "Battery and timezone set");
            Device stored = devicesRepository.findOneDeviceById(alphaId);
            check("1234".equals(attributeValue(stored.getClearAttributes(devicesConfig.getDevicesDataEncryptionKey(), false), "hide_code")), "Obfuscated hidden value keeps the stored value");
            check("lyon".equals(attributeValue(stored.getAttributes(), "clear_site")), "Attributes updated");
            check(login.equals(stored.getUpdatedBy()), "Update trace");

            // Mains powered: no battery, 100%, no voltage, no capacity, no low level (the values sent are ignored)
            DeviceUpdateBody mb = new DeviceUpdateBody();
            mb.setBatteryType(DeviceBatType.MAINS_POWERED);
            mb.setBatteryCapacity(1500);
            mb.setBatteryLowLevel(3000);
            DeviceResponseItf mr = deviceManagementService.updateDevice(login, false, alphaId, mb, req);
            check(mr.getBatteryType() == DeviceBatType.MAINS_POWERED && mr.getBatteryPercent() == 100 && mr.getBatteryLevel() == 0
                    && mr.getBatteryCapacity() == 0 && mr.getBatteryLowLevel() == 0, "Mains powered device: 100%, no voltage, no capacity");
            // Back to a battery: the battery state becomes unknown
            mb = new DeviceUpdateBody();
            mb.setBatteryType(DeviceBatType.LITHIUM_ION_3V6);
            mb.setBatteryCapacity(2600);
            mr = deviceManagementService.updateDevice(login, false, alphaId, mb, req);
            check(mr.getBatteryType() == DeviceBatType.LITHIUM_ION_3V6 && mr.getBatteryPercent() == -1 && mr.getBatteryCapacity() == 2600,
                    "Battery device after mains power: unknown level");

            DeviceSearchBody s = new DeviceSearchBody();
            s.setAnyId("ITCDEVEUI00000003");
            check(deviceManagementService.searchDevices(login, false, s, req).getTotal() == 1, "Communication id changed");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] device update failed " + x.getMessage());
        }

        // ---- Data encryption switch: the device structure is converted
        String devicesKey = devicesConfig.getDevicesDataEncryptionKey();
        if ( devicesKey == null || devicesKey.isEmpty() ) {
            expectFailure("Encryption without server key", ITParseException.class, "dev-device-encrypt-no-key", () -> {
                DeviceUpdateBody b = new DeviceUpdateBody();
                b.setDataEncrypted(true);
                deviceManagementService.updateDevice(login, false, alphaId, b, req);
            });
        } else {
            try {
                DeviceUpdateBody b = new DeviceUpdateBody();
                b.setDataEncrypted(true);
                DeviceResponseItf r = deviceManagementService.updateDevice(login, false, alphaId, b, req);
                Device stored = devicesRepository.findOneDeviceById(alphaId);
                check(r.isDataEncrypted() && stored.isDataEncrypted(), "Encryption enabled");
                check(attributeValue(stored.getAttributes(), "building").startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX)
                        && "lyon".equals(attributeValue(stored.getAttributes(), "clear_site")), "Attributes encrypted, clear_ key kept in clear");
                check(stored.getLocation().getHexLocation().startsWith(Device.ENCRYPTED_LOCATION_PREFIX), "Location encrypted");
                check(stored.getLocation().getFloor().startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX)
                        && stored.getLocation().getReferential().startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX)
                        && Math.abs(stored.getLocation().getAltitude() - 35) < 0.01 && stored.getLocation().getAccuracy() == 10,
                        "Floor and referential encrypted, altitude and accuracy in clear");
                check("2nd floor".equals(r.getLocation().getFloor()) && "Building A".equals(r.getLocation().getReferential()),
                        "Floor and referential returned decrypted");
                check("B".equals(attributeValue(r.getAttributes(), "building"))
                        && Math.abs(r.getLocation().getLatitude() - 48.8566) < 0.0001, "Encrypted data returned decrypted");

                b = new DeviceUpdateBody();
                b.setDataEncrypted(false);
                deviceManagementService.updateDevice(login, false, alphaId, b, req);
                stored = devicesRepository.findOneDeviceById(alphaId);
                check(!stored.isDataEncrypted() && "B".equals(attributeValue(stored.getAttributes(), "building"))
                        && "1234".equals(attributeValue(stored.getAttributes(), "hide_code"))
                        && !stored.getLocation().getHexLocation().startsWith(Device.ENCRYPTED_LOCATION_PREFIX)
                        && "Building A".equals(stored.getLocation().getReferential()), "Encryption disabled, structure decrypted");
            } catch (ITParseException x) {
                throw x;
            } catch (Exception x) {
                throw new ITParseException("[devices] encryption switch failed " + x.getMessage());
            }
        }

        // ---- Associated groups
        expectFailure("Associate a group without group admin role", ITRightException.class, "dev-device-grp-admin-required", () -> {
            DeviceGroupsUpdateBody b = new DeviceGroupsUpdateBody();
            b.setAdd(new ArrayList<>(List.of(foreign)));
            deviceManagementService.updateDeviceGroups(login, false, betaId, b, req);
        });
        expectFailure("Remove the last group", ITParseException.class, "dev-device-groups-last", () -> {
            DeviceGroupsUpdateBody b = new DeviceGroupsUpdateBody();
            b.setRemove(new ArrayList<>(List.of(owned)));
            deviceManagementService.updateDeviceGroups(login, false, betaId, b, req);
        });
        expectFailure("Add and remove the same group", ITParseException.class, "dev-device-groups-conflict", () -> {
            DeviceGroupsUpdateBody b = new DeviceGroupsUpdateBody();
            b.setAdd(new ArrayList<>(List.of(sub)));
            b.setRemove(new ArrayList<>(List.of(sub)));
            deviceManagementService.updateDeviceGroups(login, false, betaId, b, req);
        });
        expectFailure("Empty group change", ITParseException.class, "dev-device-groups-empty", () ->
            deviceManagementService.updateDeviceGroups(login, false, betaId, new DeviceGroupsUpdateBody(), req)
        );
        try {
            DeviceGroupsUpdateBody b = new DeviceGroupsUpdateBody();
            b.setAdd(new ArrayList<>(List.of(sub)));
            DeviceResponseItf r = deviceManagementService.updateDeviceGroups(login, false, betaId, b, req);
            check(r.getAssociatedGroups().size() == 2, "Group added");
            b = new DeviceGroupsUpdateBody();
            b.setRemove(new ArrayList<>(List.of(owned)));
            r = deviceManagementService.updateDeviceGroups(login, false, betaId, b, req);
            check(r.getAssociatedGroups().size() == 1 && r.getAssociatedGroups().getFirst().getGroupId().equals(sub), "Group removed");
            DeviceListResponseItf l = deviceManagementService.getGroupDevices(login, false, owned, 0, 0, false, null, null, req);
            check(!listContains(l, betaId), "Device no more in the removed group");

            // ---- Public id
            DevicePublicIdResponseItf p = deviceManagementService.generatePublicId(login, false, betaId, req);
            check(p.getPublicId().matches("^[0-9a-f]{16}$"), "Public id format");
            check(p.getPublicId().equals(deviceManagementService.getDevice(login, false, betaId, req).getPublicId()), "Public id stored");

            // ---- Logical deletion
            deviceManagementService.deleteDevice(login, false, betaId, req);
            check(devicesRepository.findOneDeviceById(betaId).getDevState() == DeviceState.DELETED, "Device logically deleted");
            l = deviceManagementService.getGroupDevices(login, false, sub, 0, 0, false, null, null, req);
            check(!listContains(l, betaId), "Deleted device hidden by default");
            DeviceSearchBody sb = new DeviceSearchBody();
            sb.setGroupId(sub);
            check(!listContains(deviceManagementService.searchDevices(login, false, sb, req), betaId), "Deleted device hidden from the default search");
            sb.setStates(new ArrayList<>(List.of(DeviceState.DELETED)));
            check(listContains(deviceManagementService.searchDevices(login, false, sb, req), betaId), "Deleted device found with the state filter");
            sb.setStates(null);
            sb.setAllStates(true);
            check(listContains(deviceManagementService.searchDevices(login, false, sb, req), betaId), "Deleted device found with all states");

            // ---- Lost device hidden from the default views, found with the advanced filters
            Device lost = devicesRepository.findOneDeviceById(alphaId);
            DeviceState previous = lost.getDevState();
            lost.setDevState(DeviceState.LOST);
            devicesRepository.save(lost);
            try {
                check(!listContains(deviceManagementService.getGroupDevices(login, false, owned, 0, 0, false, null, null, req), alphaId), "Lost device hidden from the group list");
                DeviceSearchBody lb = new DeviceSearchBody();
                lb.setName(TEST_DEVICE_PREFIX);
                check(!listContains(deviceManagementService.searchDevices(login, false, lb, req), alphaId), "Lost device hidden from the default search");
                lb.setStates(new ArrayList<>(List.of(DeviceState.LOST, DeviceState.OPEN)));
                check(listContains(deviceManagementService.searchDevices(login, false, lb, req), alphaId), "Lost device found with the state filter");
            } finally {
                lost = devicesRepository.findOneDeviceById(alphaId);
                lost.setDevState(previous);
                devicesRepository.save(lost);
            }
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            throw new ITParseException("[devices] device groups / deletion tests failed " + x.getMessage());
        }
        expectFailure("Delete twice", ITParseException.class, "dev-device-already-deleted", () ->
            deviceManagementService.deleteDevice(login, false, betaId, req)
        );
        expectFailure("Update a deleted device", ITParseException.class, "dev-device-deleted", () -> {
            DeviceUpdateBody b = new DeviceUpdateBody();
            b.setName("revive");
            deviceManagementService.updateDevice(login, false, betaId, b, req);
        });
        expectFailure("Delete a foreign device", ITRightException.class, "dev-device-admin-required", () ->
            deviceManagementService.deleteDevice(login, false, foreignId, req)
        );

        check(!devicesHistoryRepository.findDeviceHistoriesByDevId(alphaId).isEmpty(), "Device history saved on update");

        // ---- Modification history API: who / when / why, most recent first, device read rights
        try {
            DeviceHistoryResponseItf h = deviceManagementService.getDeviceHistory(login, false, alphaId, 0, 0, req);
            check(!h.getEntries().isEmpty() && h.getTotal() == devicesHistoryRepository.countDeviceHistoriesByDevId(alphaId), "History of the device with its total");
            boolean ordered = true;
            for ( int k = 1 ; k < h.getEntries().size() ; k++ ) {
                if ( h.getEntries().get(k - 1).getDateMs() < h.getEntries().get(k).getDateMs() ) ordered = false;
            }
            check(ordered, "History sorted from the most recent");
            DeviceHistoryEntryResponseItf last = h.getEntries().getFirst();
            check(last.isSelf() && !last.isSystem() && last.getDateMs() > 0
                    && last.getUpdatedBy().equals(login)
                    && ( last.getReason() == DeviceHistoryReason.DEVICE_UPDATE || last.getReason() == DeviceHistoryReason.DEVICE_COMMUNICATION_CHANGE ),
                    "History entry gives who, when and why");
            check(deviceManagementService.getDeviceHistory(login, false, alphaId, 0, 1, req).getEntries().size() == 1, "History paginated");
            DeviceHistoryResponseItf hb = deviceManagementService.getDeviceHistory(login, false, betaId, 0, 0, req);
            check(hb.getEntries().getFirst().getReason() == DeviceHistoryReason.DEVICE_DELETION
                    && hb.getEntries().stream().anyMatch(e -> e.getReason() == DeviceHistoryReason.DEVICE_GROUP_CHANGE),
                    "History of a deleted device readable with the group change and the deletion");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            log.error("[devices] device history tests failed", x);
            throw new ITParseException("[devices] device history tests failed " + x.getMessage());
        }
        expectFailure("History of a foreign device", ITRightException.class, "dev-device-forbidden", () ->
            deviceManagementService.getDeviceHistory(login, false, foreignId, 0, 0, req)
        );
        expectFailure("History with an invalid id", ITParseException.class, "dev-device-invalid-id", () ->
            deviceManagementService.getDeviceHistory(login, false, "{\"$ne\":1}", 0, 0, req)
        );
        expectFailure("History with an invalid size", ITParseException.class, "dev-device-size-invalid", () ->
            deviceManagementService.getDeviceHistory(login, false, alphaId, 0, devicesConfig.getDevicesDeviceSearchMaxPageSize() + 1, req)
        );

        // ---- Virtual (personal) group of the user: user_ + login, longer than a standard group shortId
        final String virtual = "user_" + login;
        Device personal = testDevice("personal", login, virtual, DeviceState.OPEN);
        try {
            DeviceNameListResponseItf vn = deviceManagementService.getGroupDeviceNames(login, false, virtual, 10, null, null, req);
            check(vn.getTotal() == 1 && vn.getDevices().getFirst().getId().equals(personal.getId()), "Name list of the user virtual group");
            check(listContains(deviceManagementService.getGroupDevices(login, false, virtual, 0, 0, false, null, null, req), personal.getId()),
                    "Device list of the user virtual group");
            DeviceSearchBody vs = new DeviceSearchBody();
            vs.setGroupId(virtual);
            check(listContains(deviceManagementService.searchDevices(login, false, vs, req), personal.getId()), "Search in the user virtual group");
            DeviceResponseItf vd = deviceManagementService.getDevice(login, false, personal.getId(), req);
            check(vd.getRoles().contains(DeviceRole.READ) && vd.getAssociatedGroups().stream().anyMatch(g -> g.getGroupId().equals(virtual)),
                    "Device of the virtual group readable with its group");
        } catch (ITParseException x) {
            throw x;
        } catch (Exception x) {
            log.error("[devices] virtual group tests failed", x);
            throw new ITParseException("[devices] virtual group tests failed " + x.getMessage());
        } finally {
            devicesRepository.delete(personal);
            deviceCache.flushDevice(personal.getId());
        }
        expectFailure("Virtual group of an unknown user", ITNotFoundException.class, "dev-device-group-not-found", () ->
            deviceManagementService.getGroupDevices(login, false, "user_" + "0".repeat(64), 0, 0, false, null, null, req)
        );
        // ---- Address geocoding (common service), never calls Google in the tests: input checks and configuration
        expectFailure("Geocoding without address", ITParseException.class, "common-geoc-address-required", () ->
            googleAddressGeocodingService.geocodeAddress(login, new AddressGeocodingBody(), req)
        );
        expectFailure("Geocoding with script", ITHackerException.class, "common-geoc-suspicious-input", () -> {
            AddressGeocodingBody g = new AddressGeocodingBody();
            g.setAddress("<script>alert(1)</script>");
            googleAddressGeocodingService.geocodeAddress(login, g, req);
        });
        expectFailure("Geocoding with invalid language", ITParseException.class, "common-geoc-language-invalid", () -> {
            AddressGeocodingBody g = new AddressGeocodingBody();
            g.setAddress("10 rue de Rivoli, Paris");
            g.setLanguage("fr;en");
            googleAddressGeocodingService.geocodeAddress(login, g, req);
        });
        if ( commonConfig.getGoogleApiKey() == null || commonConfig.getGoogleApiKey().isEmpty() ) {
            expectFailure("Geocoding without Google key", ITNotFoundException.class, "common-geoc-disabled", () -> {
                AddressGeocodingBody g = new AddressGeocodingBody();
                g.setAddress("10 rue de Rivoli, Paris");
                googleAddressGeocodingService.geocodeAddress(login, g, req);
            });
        }

        commonTestsService.success("[devices] Device management tests passed");
    }

    /**
     * Remove the test families and restore the test user roles and groups
     */
    public void cleanTests() {
        cleanDevices();
        cleanFamilies();
        if ( savedRoles == null ) return;
        try {
            User u = userCache.getUser(UsersTestsService.testNormalUserLogin);
            u.setRoles(savedRoles);
            u.setGroups(savedGroups);
            userCache.saveUser(u);
        } catch (ITNotFoundException x) {
            log.warn("[devices] Test user not found during cleaning");
        }
    }

}
