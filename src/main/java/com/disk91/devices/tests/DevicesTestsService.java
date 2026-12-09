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
import com.disk91.devices.mdb.entities.sub.DevAttribute;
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
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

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
 */
@Service
public class DevicesTestsService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    public static final String TEST_VENDOR = "itc-test-vendor";
    public static final String TEST_FOREIGN_OWNER = "itc-test-foreign-owner";
    public static final String TEST_GROUP_NAME = "itc-test-devices-family-group";
    public static final String TEST_FOREIGN_GROUP_NAME = "itc-test-devices-family-foreign-group";
    public static final String TEST_SUB_GROUP_NAME = "itc-test-devices-family-sub-group";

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
            DeviceFamilyResponseItf r = deviceFamilyService.createFamily(login, false, false, b, req);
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
            u = new DeviceFamilyUpdateBody();
            u.setAttributes(new ArrayList<>());
            r = deviceFamilyService.updateFamily(login, false, false, r.getId(), u, req);
            check(r.getAttributes().isEmpty(), "Family attributes removed");

            // Defaults copied into a device
            Device dev = Device.newDevice(login);
            dev.applyFamily(deviceFamilyCache.getFamily(r.getId()));
            check(r.getId().equals(dev.getFamilyId()) && dev.getBatteryCapacity() == 1200 && dev.getBatteryType() == DeviceBatType.LITHIUM_ION_3V6
                    && dev.isDataEncrypted() && !dev.isDynamicLocation(), "Device defaults applied to a device");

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
    }

    /**
     * Remove the test families and restore the test user roles and groups
     */
    public void cleanTests() {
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
