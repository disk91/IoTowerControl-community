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
package com.disk91.devices.services;

import com.disk91.audit.integration.AuditIntegration;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITHackerException;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.devices.api.interfaces.*;
import com.disk91.devices.config.ActionCatalog;
import com.disk91.devices.config.DevicesConfig;
import com.disk91.devices.interfaces.*;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.common.interfaces.KeyValues;
import com.disk91.devices.mdb.entities.DeviceFamily;
import com.disk91.devices.mdb.entities.sub.DevFamilyDecoder;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;
import com.disk91.devices.mdb.entities.sub.DevFamilyHierarchy;
import com.disk91.devices.mdb.repositories.DeviceFamilyRepository;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.groups.services.GroupsServices;
import com.disk91.groups.tools.GroupsHierarchySimplified;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UserGroupRolesService;
import com.disk91.users.services.UsersRolesCache;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class DeviceFamilyService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DevicesConfig devicesConfig;

    @Autowired
    protected DeviceFamilyRepository deviceFamilyRepository;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected UserCommon userCommon;

    @Autowired
    protected GroupsServices groupsServices;

    @Autowired
    protected UserGroupRolesService userGroupRolesService;

    @Autowired
    protected AuditIntegration auditIntegration;

    // Allowed formats, any other character is rejected
    protected static final Pattern ID_PATTERN = Pattern.compile("^[0-9a-fA-F]{24}$");
    protected static final Pattern FIELD_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_\\-]+$");
    protected static final Pattern TOKEN_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9 _.+/\\-]*$");
    protected static final Pattern ICON_PATTERN = Pattern.compile("^[A-Za-z0-9_:./\\-]*$");
    protected static final Pattern GROUP_PATTERN = Pattern.compile("^[A-Za-z0-9_\\-]+$");
    protected static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}&&[^\\r\\n\\t]]");

    // Script / markup injection and NoSQL operator injection patterns, never legitimate in a device family
    protected static final Pattern SUSPICIOUS_PATTERN = Pattern.compile(
            "(?i)(<\\s*/?\\s*(script|iframe|object|embed|svg|img|link|style)\\b"
                    + "|javascript\\s*:"
                    + "|\\bon(load|error|click|mouseover|focus|blur)\\s*="
                    + "|\\{\\s*\"?\\$[a-z]+)"
    );

    // ================================================================================================================
    // COMMON TOOLS
    // ================================================================================================================

    /**
     * Load the requesting user, verifying it is active and registered
     * @param requester - login or apikey of the requester
     * @return the user structure
     * @throws ITRightException - when the user does not exist or is not active
     */
    protected User getRequester(String requester) throws ITRightException {
        try {
            return userCommon.getUser(requester);
        } catch (ITNotFoundException x) {
            log.warn("[devices] Device family request from an unknown or inactive user {}", requester);
            throw new ITRightException("dev-family-user-not-found");
        }
    }

    /**
     * Get all the groups giving read access to shared families: the groups accessible to the requester as computed
     * by the users module (user groups and ACL groups, or apikey ACL groups, with all their sub-groups).
     * A family shared with one of these groups is readable. Virtual (personal) groups are excluded as a family
     * can't be shared with them.
     * When the group hierarchy can't be resolved (a group missing), only the public and owned families stay
     * accessible.
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN, no group needed as everything is accessible
     * @return set of group shortIds, empty when none
     */
    public HashSet<String> getAccessGroups(String requester, boolean isGodAdmin) {
        HashSet<String> groups = new HashSet<>();
        if ( isGodAdmin ) return groups;
        try {
            List<GroupsHierarchySimplified> roots = userGroupRolesService.getAvailableGroups(requester, true, true, false);
            flattenGroups(roots, groups);
        } catch (ITParseException x) {
            log.warn("[devices] Unable to resolve the groups of {}, shared families not accessible : {}", requester, x.getMessage());
        }
        return groups;
    }

    /**
     * Collect the shortIds of a group hierarchy, recursively
     * @param nodes - hierarchy nodes, can be null
     * @param groups - collected shortIds (the set protects against groups having multiple parents)
     */
    public static void flattenGroups(List<GroupsHierarchySimplified> nodes, Set<String> groups) {
        if ( nodes == null ) return;
        for ( GroupsHierarchySimplified n : nodes ) {
            if ( n == null || n.getShortId() == null ) continue;
            // Already visited branch, no need to go deeper
            if ( !groups.add(n.getShortId()) ) continue;
            flattenGroups(n.getChildren(), groups);
        }
    }

    /**
     * Verify a family id format before querying the database
     * @param id - family id
     * @throws ITParseException - when the format is invalid
     */
    protected void checkId(String id) throws ITParseException {
        if ( id == null || !ID_PATTERN.matcher(id).matches() ) {
            throw new ITParseException("dev-family-invalid-id");
        }
    }

    /**
     * Detect script / markup / NoSQL operator injection attempts in a user input
     * @param value - user input, can be null
     * @param requester - requester for logging
     * @throws ITHackerException - when the input looks like an attack
     */
    protected void checkSuspicious(String value, String requester) throws ITHackerException {
        if ( value != null && SUSPICIOUS_PATTERN.matcher(value).find() ) {
            log.warn("[devices] Suspicious input detected in device family request from {}", requester);
            throw new ITHackerException("dev-family-suspicious-input");
        }
    }

    /**
     * Normalize a free-form classification token (vendor, type, model, version, tag): trimmed, lower case,
     * multiple spaces collapsed
     * @param s - raw value, can be null
     * @return normalized value, empty string when null
     */
    public static String normalizeToken(String s) {
        if ( s == null ) return "";
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /**
     * Return true when the requester can read the family
     * @param f - the family
     * @param login - requester login
     * @param groups - requester access groups, sub-groups included
     * @param isGodAdmin - requester is god admin
     * @return true when readable
     */
    protected boolean canRead(DeviceFamily f, String login, Set<String> groups, boolean isGodAdmin) {
        if ( isGodAdmin ) return true;
        if ( f.getScope() == DeviceFamilyScope.PUBLIC ) return true;
        if ( f.isOwner(login) ) return true;
        return f.isSharedWithOneOf(groups);
    }

    /**
     * Build the displayable list of the groups a family is shared with, with the group names.
     * The owner and god admins get all the groups; other readers only get the groups they can access, so the
     * name of a group they are not member of is never disclosed.
     * @param f - the family
     * @param editable - true when the requester is the owner or a god admin
     * @param accessGroups - groups accessible to the requester (sub-groups included), used when not editable
     * @param names - group name cache shared during one request (thread safe), can be null
     * @return the group list, empty when the family is not shared
     */
    protected ArrayList<DeviceFamilyGroupResponseItf> buildSharedGroups(
            DeviceFamily f,
            boolean editable,
            Set<String> accessGroups,
            Map<String, String> names
    ) {
        ArrayList<DeviceFamilyGroupResponseItf> result = new ArrayList<>();
        if ( f.getScope() != DeviceFamilyScope.SHARED || f.getSharedWith() == null ) return result;
        for ( String g : f.getSharedWith() ) {
            if ( !editable && (accessGroups == null || !accessGroups.contains(g)) ) continue;
            String name = ( names != null ) ? names.get(g) : null;
            if ( name == null ) {
                try {
                    name = groupsServices.getGroupByShortId(g).getName();
                } catch (ITNotFoundException x) {
                    // Group deleted since the sharing, display its id
                    name = g;
                }
                if ( names != null ) names.put(g, name);
            }
            result.add(DeviceFamilyGroupResponseItf.of(g, name));
        }
        return result;
    }

    /**
     * Build the detailed response of a family for the requester, sharing information restricted to what
     * the requester can see
     * @param f - the family
     * @param editable - true when the requester is the owner or a god admin
     * @param accessGroups - groups accessible to the requester, used when not editable
     * @return the response
     */
    protected DeviceFamilyResponseItf buildResponse(DeviceFamily f, boolean editable, Set<String> accessGroups) {
        DeviceFamilyResponseItf r = new DeviceFamilyResponseItf();
        r.buildFrom(f, editable);
        r.setSharedGroups(buildSharedGroups(f, editable, accessGroups, null));
        if ( !editable ) {
            ArrayList<String> visible = new ArrayList<>();
            for ( DeviceFamilyGroupResponseItf g : r.getSharedGroups() ) visible.add(g.getShortId());
            r.setSharedWith(visible);
        }
        return r;
    }

    // ================================================================================================================
    // VALIDATION (public for unit testing)
    // ================================================================================================================

    /**
     * Validate and normalize the family name
     * @param name - raw name
     * @param requester - requester for logging
     * @return trimmed name
     * @throws ITParseException - when empty, too long or with control characters
     * @throws ITHackerException - when an injection attempt is detected
     */
    public String validateName(String name, String requester) throws ITParseException, ITHackerException {
        if ( name == null || name.isBlank() ) throw new ITParseException("dev-family-name-required");
        String n = name.trim();
        checkSuspicious(n, requester);
        if ( n.length() > devicesConfig.getDevicesFamilyNameMaxLength() ) throw new ITParseException("dev-family-name-too-long");
        if ( CONTROL_CHARS.matcher(n).find() || n.contains("\n") ) throw new ITParseException("dev-family-name-invalid");
        return n;
    }

    /**
     * Validate and normalize the family description
     * @param description - raw description, can be null
     * @param requester - requester for logging
     * @return trimmed description, empty when null
     * @throws ITParseException - when too long or with control characters
     * @throws ITHackerException - when an injection attempt is detected
     */
    public String validateDescription(String description, String requester) throws ITParseException, ITHackerException {
        if ( description == null ) return "";
        String d = description.trim();
        checkSuspicious(d, requester);
        if ( d.length() > devicesConfig.getDevicesFamilyDescriptionMaxLength() ) throw new ITParseException("dev-family-desc-too-long");
        if ( CONTROL_CHARS.matcher(d).find() ) throw new ITParseException("dev-family-desc-invalid");
        return d;
    }

    /**
     * Validate the icon name
     * @param icon - raw icon name, can be null
     * @param requester - requester for logging
     * @return trimmed icon, empty when null
     * @throws ITParseException - when too long or with forbidden characters
     * @throws ITHackerException - when an injection attempt is detected
     */
    public String validateIcon(String icon, String requester) throws ITParseException, ITHackerException {
        if ( icon == null ) return "";
        String i = icon.trim();
        checkSuspicious(i, requester);
        if ( i.length() > devicesConfig.getDevicesFamilyIconMaxLength() || !ICON_PATTERN.matcher(i).matches() ) {
            throw new ITParseException("dev-family-icon-invalid");
        }
        return i;
    }

    /**
     * Validate and normalize the data structure: unique valid names, known enums, defaults applied,
     * coherence between type, array and aggregation.
     * @param fields - raw field list, can be null
     * @param requester - requester for logging
     * @return normalized copy of the field list
     * @throws ITParseException - when one of the fields is invalid
     * @throws ITHackerException - when an injection attempt is detected
     */
    public ArrayList<DevFamilyField> validateDataStruct(List<DevFamilyField> fields, String requester)
            throws ITParseException, ITHackerException {
        ArrayList<DevFamilyField> result = new ArrayList<>();
        if ( fields == null ) return result;
        if ( fields.size() > devicesConfig.getDevicesFamilyFieldsMax() ) throw new ITParseException("dev-family-too-many-fields");

        HashSet<String> names = new HashSet<>();
        EnumSet<DeviceCharacteristic> characteristics = EnumSet.noneOf(DeviceCharacteristic.class);
        for ( DevFamilyField f : fields ) {
            if ( f == null ) throw new ITParseException("dev-family-field-invalid");

            // Name is the key used by the decoder output, it must be unique and safe
            if ( f.getName() == null || f.getName().isBlank() ) throw new ITParseException("dev-family-field-name-required");
            String name = f.getName().trim();
            checkSuspicious(name, requester);
            if ( name.length() > devicesConfig.getDevicesFamilyFieldNameMaxLength() ) throw new ITParseException("dev-family-field-name-long");
            if ( !FIELD_NAME_PATTERN.matcher(name).matches() ) throw new ITParseException("dev-family-field-name-invalid");
            if ( !names.add(name) ) throw new ITParseException("dev-family-field-name-dup");

            String desc = ( f.getDescription() != null ) ? f.getDescription().trim() : "";
            checkSuspicious(desc, requester);
            if ( desc.length() > devicesConfig.getDevicesFamilyFieldDescriptionMaxLength() ) throw new ITParseException("dev-family-field-desc-long");

            // Enums: UNKNOWN means the API received a value not in the catalog
            if ( f.getType() == null || f.getType() == DeviceFamilyFieldType.UNKNOWN ) throw new ITParseException("dev-family-field-type-invalid");
            DeviceFamilyFieldUnit unit = ( f.getUnit() != null ) ? f.getUnit() : DeviceFamilyFieldUnit.NONE;
            if ( unit == DeviceFamilyFieldUnit.UNKNOWN ) throw new ITParseException("dev-family-field-unit-invalid");
            DeviceFamilyAggregation aggregation = ( f.getAggregation() != null ) ? f.getAggregation() : DeviceFamilyAggregation.NONE;
            if ( aggregation == DeviceFamilyAggregation.UNKNOWN ) throw new ITParseException("dev-family-field-aggr-invalid");

            // Numeric aggregations need numeric scalar values
            if ( aggregation.isNumericOnly() && !f.getType().isNumeric() ) throw new ITParseException("dev-family-field-aggr-type");
            if ( f.getIsArray() && !aggregation.isArrayCompatible() ) throw new ITParseException("dev-family-field-aggr-array");
            // Encryption works on string and numeric values
            if ( f.getEncrypted() && f.getType() == DeviceFamilyFieldType.BOOLEAN ) throw new ITParseException("dev-family-field-encrypt-type");

            // Device characteristic: one numeric value copied in the device (clear), the unit gives the characteristic
            if ( f.getIsDeviceCharacteristic() ) {
                if ( !f.getType().isNumeric() || f.getIsArray() ) throw new ITParseException("dev-family-field-char-type");
                if ( f.getEncrypted() ) throw new ITParseException("dev-family-field-char-crypt");
                DeviceCharacteristic c = DeviceCharacteristic.fromUnit(unit);
                if ( c == null ) throw new ITParseException("dev-family-field-char-unit");
                if ( !characteristics.add(c) ) throw new ITParseException("dev-family-field-char-dup");
            }

            DevFamilyField n = new DevFamilyField();
            n.setName(name);
            n.setDescription(desc);
            n.setType(f.getType());
            n.setIsArray(f.getIsArray());
            n.setUnit(unit);
            n.setIsMandatory(f.getIsMandatory());
            n.setAggregation(aggregation);
            n.setEncrypted(f.getEncrypted());
            n.setIsDeviceCharacteristic(f.getIsDeviceCharacteristic());
            result.add(n);
        }

        // A position needs both latitude and longitude, altitude and accuracy complete it
        boolean anyPosition = characteristics.stream().anyMatch(DeviceCharacteristic::isPosition);
        if ( anyPosition && !(characteristics.contains(DeviceCharacteristic.LATITUDE) && characteristics.contains(DeviceCharacteristic.LONGITUDE)) ) {
            throw new ITParseException("dev-family-field-char-position");
        }
        return result;
    }

    /**
     * Verify the encryption choice of the existing fields is not modified by an update. The encryption of a field is
     * chosen when the field is created (family creation, or field added by an update, its data only start arriving
     * from that moment): an existing field keeps its encryption flag.
     * @param previous - data structure before the update
     * @param updated - validated data structure requested by the update
     * @throws ITParseException - when the encryption of an existing field is changed
     */
    public static void checkEncryptionUnchanged(List<DevFamilyField> previous, List<DevFamilyField> updated)
            throws ITParseException {
        HashMap<String, Boolean> before = new HashMap<>();
        if ( previous != null ) {
            for ( DevFamilyField f : previous ) {
                if ( f != null && f.getName() != null ) before.put(f.getName(), f.getEncrypted());
            }
        }
        if ( updated == null ) return;
        for ( DevFamilyField f : updated ) {
            Boolean was = before.get(f.getName());
            // New field: free choice
            if ( was != null && f.getEncrypted() != was ) throw new ITParseException("dev-family-field-encrypt-lock");
        }
    }

    // Device defaults limits
    public static final int BATTERY_CAPACITY_MAX_MAH = 10_000_000;
    // Attribute type and key: identifiers, letters, digits and _ . -
    protected static final Pattern ATTRIBUTE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]{1,64}$");

    /**
     * Validate the timezone of the device defaults: an IANA region id (Europe/Paris) or UTC. Fixed offsets (+02:00)
     * are refused as they do not follow the daylight saving time.
     * @param timezone - timezone id, null or empty means UTC
     * @return the timezone id, trimmed
     * @throws ITParseException - when the timezone is unknown
     */
    public String validateTimezone(String timezone) throws ITParseException {
        if ( timezone == null || timezone.isBlank() ) return Device.DEFAULT_TIMEZONE;
        String tz = timezone.trim();
        if ( tz.length() > 64 || !ZoneId.getAvailableZoneIds().contains(tz) ) throw new ITParseException("dev-family-timezone-invalid");
        return tz;
    }

    /**
     * Validate the battery capacity of the device defaults
     * @param capacity - capacity in mAh, 0 when unknown
     * @return the capacity
     * @throws ITParseException - when out of range
     */
    public int validateBatteryCapacity(int capacity) throws ITParseException {
        if ( capacity < 0 || capacity > BATTERY_CAPACITY_MAX_MAH ) throw new ITParseException("dev-family-bat-capa-invalid");
        return capacity;
    }

    /**
     * Validate the battery low level of the device defaults
     * @param lowLevel - low level in mV, 0 to apply the default of the battery type
     * @return the low level
     * @throws ITParseException - when out of range
     */
    public int validateBatteryLowLevel(int lowLevel) throws ITParseException {
        if ( lowLevel < 0 || lowLevel > Device.BATTERY_MAX_MV ) throw new ITParseException("dev-family-bat-low-invalid");
        return lowLevel;
    }

    /**
     * Validate and normalize the attributes added to every device of the family. Types are unique, keys are unique
     * in a type, values are trimmed and checked against injections.
     * @param attributes - raw attributes, null means none
     * @param requester - requester for logging purpose
     * @return the normalized attributes, a new list
     * @throws ITParseException - when an attribute is invalid or a limit is reached
     * @throws ITHackerException - when an injection attempt is detected
     */
    public ArrayList<DevAttribute> validateAttributes(List<DevAttribute> attributes, String requester)
            throws ITParseException, ITHackerException {
        ArrayList<DevAttribute> result = new ArrayList<>();
        if ( attributes == null ) return result;
        if ( attributes.size() > devicesConfig.getDevicesFamilyAttributesMax() ) throw new ITParseException("dev-family-attr-too-many");

        HashSet<String> types = new HashSet<>();
        for ( DevAttribute a : attributes ) {
            if ( a == null || a.getType() == null ) throw new ITParseException("dev-family-attr-type-invalid");
            String type = a.getType().trim();
            checkSuspicious(type, requester);
            if ( !ATTRIBUTE_ID_PATTERN.matcher(type).matches() ) throw new ITParseException("dev-family-attr-type-invalid");
            if ( !types.add(type) ) throw new ITParseException("dev-family-attr-type-dup");
            if ( a.getParams() == null || a.getParams().isEmpty() ) throw new ITParseException("dev-family-attr-key-invalid");
            if ( a.getParams().size() > devicesConfig.getDevicesFamilyAttributeParamsMax() ) throw new ITParseException("dev-family-attr-params-many");

            DevAttribute n = new DevAttribute();
            n.setType(type);
            n.setParams(new ArrayList<>());
            HashSet<String> keys = new HashSet<>();
            for ( KeyValues kv : a.getParams() ) {
                if ( kv == null || kv.getKey() == null ) throw new ITParseException("dev-family-attr-key-invalid");
                String key = kv.getKey().trim();
                checkSuspicious(key, requester);
                if ( !ATTRIBUTE_ID_PATTERN.matcher(key).matches() ) throw new ITParseException("dev-family-attr-key-invalid");
                if ( !keys.add(key) ) throw new ITParseException("dev-family-attr-key-dup");
                if ( kv.getValues() == null || kv.getValues().size() > devicesConfig.getDevicesFamilyAttributeValuesMax() ) {
                    throw new ITParseException("dev-family-attr-value-invalid");
                }
                ArrayList<String> values = new ArrayList<>();
                for ( String v : kv.getValues() ) {
                    if ( v == null ) throw new ITParseException("dev-family-attr-value-invalid");
                    String value = v.trim();
                    checkSuspicious(value, requester);
                    if ( value.length() > devicesConfig.getDevicesFamilyAttributeValueMaxLength() ) throw new ITParseException("dev-family-attr-value-invalid");
                    values.add(value);
                }
                KeyValues nkv = new KeyValues();
                nkv.setKey(key);
                nkv.setValues(values);
                n.getParams().add(nkv);
            }
            result.add(n);
        }
        return result;
    }

    /**
     * Validate the decoder configuration
     * @param decoder - raw decoder configuration
     * @return normalized copy of the decoder
     * @throws ITParseException - when missing, unknown or not yet implemented
     */
    public DevFamilyDecoder validateDecoder(DevFamilyDecoder decoder) throws ITParseException {
        if ( decoder == null || decoder.getType() == null ) throw new ITParseException("dev-family-decoder-required");
        if ( decoder.getType() == DeviceFamilyDecoderType.UNKNOWN ) throw new ITParseException("dev-family-decoder-invalid");
        if ( !decoder.getType().isImplemented() ) throw new ITParseException("dev-family-decoder-not-impl");
        return decoder.clone();
    }

    /**
     * Validate and normalize a free-form classification token
     * @param value - raw value
     * @param requester - requester for logging
     * @return normalized token, empty when null
     * @throws ITParseException - when too long or with forbidden characters
     * @throws ITHackerException - when an injection attempt is detected
     */
    protected String validateToken(String value, String requester) throws ITParseException, ITHackerException {
        checkSuspicious(value, requester);
        String t = normalizeToken(value);
        if ( t.isEmpty() ) return t;
        if ( t.length() > devicesConfig.getDevicesFamilyHierarchyMaxLength() ) throw new ITParseException("dev-family-hierarchy-too-long");
        if ( !TOKEN_PATTERN.matcher(t).matches() ) throw new ITParseException("dev-family-hierarchy-invalid");
        return t;
    }

    /**
     * Validate and normalize the hierarchy, vendor is required, types are deduplicated
     * @param h - raw hierarchy
     * @param requester - requester for logging
     * @return normalized copy of the hierarchy
     * @throws ITParseException - when invalid
     * @throws ITHackerException - when an injection attempt is detected
     */
    public DevFamilyHierarchy validateHierarchy(DevFamilyHierarchy h, String requester) throws ITParseException, ITHackerException {
        if ( h == null ) throw new ITParseException("dev-family-vendor-required");
        DevFamilyHierarchy n = new DevFamilyHierarchy();
        n.setVendor(validateToken(h.getVendor(), requester));
        if ( n.getVendor().isEmpty() ) throw new ITParseException("dev-family-vendor-required");
        n.setModel(validateToken(h.getModel(), requester));
        n.setVersion(validateToken(h.getVersion(), requester));

        LinkedHashSet<String> types = new LinkedHashSet<>();
        if ( h.getType() != null ) {
            for ( String t : h.getType() ) {
                String nt = validateToken(t, requester);
                if ( !nt.isEmpty() ) types.add(nt);
            }
        }
        if ( types.size() > devicesConfig.getDevicesFamilyHierarchyTypesMax() ) throw new ITParseException("dev-family-too-many-types");
        n.setType(new ArrayList<>(types));
        return n;
    }

    /**
     * Validate and normalize the tags, deduplicated, empty values removed
     * @param tags - raw tags, can be null
     * @param requester - requester for logging
     * @return normalized tag list
     * @throws ITParseException - when invalid
     * @throws ITHackerException - when an injection attempt is detected
     */
    public ArrayList<String> validateTags(List<String> tags, String requester) throws ITParseException, ITHackerException {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if ( tags == null ) return new ArrayList<>();
        for ( String t : tags ) {
            checkSuspicious(t, requester);
            String nt = normalizeToken(t);
            if ( nt.isEmpty() ) continue;
            if ( nt.length() > devicesConfig.getDevicesFamilyTagMaxLength() ) throw new ITParseException("dev-family-tag-too-long");
            if ( !TOKEN_PATTERN.matcher(nt).matches() ) throw new ITParseException("dev-family-tag-invalid");
            result.add(nt);
        }
        if ( result.size() > devicesConfig.getDevicesFamilyTagsMax() ) throw new ITParseException("dev-family-too-many-tags");
        return new ArrayList<>(result);
    }

    /**
     * Validate the scope and the sharing groups, verifying the requester rights:
     * - public scope requires god admin
     * - shared scope requires group admin (or god admin) and, for every newly added group, the requester must
     *   own the group (direct membership with group admin / device admin role) or have an ACL with group admin
     *   or device admin role on it. God admin bypasses the group membership check.
     * Groups already shared (update) are not re-verified so removing groups is always possible.
     *
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param isGroupAdmin - requester has ROLE_GROUP_ADMIN
     * @param scope - requested scope
     * @param sharedWith - requested groups, can be null
     * @param alreadyShared - groups already shared before the request (update), can be null
     * @param checkScopeRight - false to skip the scope role check (scope unchanged on update)
     * @return normalized, deduplicated list of groups (empty when scope is not shared)
     * @throws ITParseException - when the scope or the groups are invalid
     * @throws ITRightException - when the requester cannot use the scope or one of the groups
     * @throws ITHackerException - when an injection attempt is detected
     */
    protected ArrayList<String> validateSharing(
            String requester,
            boolean isGodAdmin,
            boolean isGroupAdmin,
            DeviceFamilyScope scope,
            List<String> sharedWith,
            List<String> alreadyShared,
            boolean checkScopeRight
    ) throws ITParseException, ITRightException, ITHackerException {

        if ( scope == null ) throw new ITParseException("dev-family-scope-required");
        if ( scope == DeviceFamilyScope.UNKNOWN ) throw new ITParseException("dev-family-scope-invalid");

        // Scope level rights
        if ( checkScopeRight ) {
            if ( scope == DeviceFamilyScope.PUBLIC && !isGodAdmin ) {
                log.warn("[devices] User {} attempted to make a device family public without god admin role", requester);
                throw new ITRightException("dev-family-public-forbidden");
            }
            if ( scope == DeviceFamilyScope.SHARED && !isGodAdmin && !isGroupAdmin ) {
                log.warn("[devices] User {} attempted to share a device family without group admin role", requester);
                throw new ITRightException("dev-family-shared-forbidden");
            }
        }

        // Only shared families have groups
        if ( scope != DeviceFamilyScope.SHARED ) {
            if ( sharedWith != null && !sharedWith.isEmpty() ) throw new ITParseException("dev-family-shared-not-allowed");
            return new ArrayList<>();
        }
        if ( sharedWith == null || sharedWith.isEmpty() ) throw new ITParseException("dev-family-shared-empty");

        LinkedHashSet<String> groups = new LinkedHashSet<>();
        for ( String g : sharedWith ) {
            checkSuspicious(g, requester);
            if ( g == null || g.isBlank() ) continue;
            String ng = g.trim();
            // A virtual group is a personal group, sharing with it makes no sense
            if ( Group.isVirtualGroup(ng) ) throw new ITParseException("dev-family-group-virtual");
            if ( !GROUP_PATTERN.matcher(ng).matches() ) throw new ITParseException("dev-family-group-invalid");
            groups.add(ng);
        }
        if ( groups.isEmpty() ) throw new ITParseException("dev-family-shared-empty");
        if ( groups.size() > devicesConfig.getDevicesFamilySharedMaxGroups() ) throw new ITParseException("dev-family-shared-too-many");

        for ( String g : groups ) {
            if ( alreadyShared != null && alreadyShared.contains(g) ) continue;
            try {
                groupsServices.getGroupByShortId(g);
            } catch (ITNotFoundException x) {
                throw new ITParseException("dev-family-group-not-found");
            }

            if ( !isGodAdmin ) {
                try {
                    userCommon.getUserWithRolesAndGroups(
                            requester,
                            UsersRolesCache.StandardRoles.ROLE_GROUP_ADMIN.getRoleName(),
                            UsersRolesCache.StandardRoles.ROLE_DEVICE_ADMIN.getRoleName(),
                            g,
                            false
                    );
                } catch (ITRightException | ITNotFoundException x) {
                    log.warn("[devices] User {} attempted to share a device family with group {} without rights", requester, g);
                    throw new ITRightException("dev-family-group-forbidden");
                }
            }
        }
        return new ArrayList<>(groups);
    }

    // ================================================================================================================
    // CREATE
    // ================================================================================================================

    /**
     * Create a device family. The requester becomes the owner.
     * Public scope requires god admin, shared scope requires group admin with rights on each group.
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param isGroupAdmin - requester has ROLE_GROUP_ADMIN
     * @param body - creation body
     * @param req - request for IP tracing
     * @return the created family
     * @throws ITParseException - when the body is invalid
     * @throws ITRightException - when the requester cannot create the family with the requested scope / groups
     * @throws ITHackerException - when an injection attempt is detected
     */
    public DeviceFamilyResponseItf createFamily(
            String requester,
            boolean isGodAdmin,
            boolean isGroupAdmin,
            DeviceFamilyCreateBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITHackerException {

        if ( body == null ) throw new ITParseException("dev-family-body-required");
        User user = getRequester(requester);

        // Rights first, to not give hints on the validation to non authorized users
        ArrayList<String> sharedWith = validateSharing(
                requester, isGodAdmin, isGroupAdmin, body.getScope(), body.getSharedWith(), null, true
        );

        DeviceFamily f = DeviceFamily.newDeviceFamily(user.getLogin(), body.getScope(), Now.NowUtcMs());
        f.setSharedWith(sharedWith);
        f.setName(validateName(body.getName(), requester));
        f.setDescription(validateDescription(body.getDescription(), requester));
        f.setIcon(validateIcon(body.getIcon(), requester));
        f.setDataStruct(validateDataStruct(body.getDataStruct(), requester));
        f.setDecoder(validateDecoder(body.getDecoder()));
        f.setTags(validateTags(body.getTags(), requester));
        f.setHierarchy(validateHierarchy(body.getHierarchy(), requester));
        // Device defaults
        f.setBatteryType( (body.getBatteryType() != null) ? body.getBatteryType() : DeviceBatType.UNKNOWN_BATTERY_TYPE );
        f.setBatteryCapacity(validateBatteryCapacity(body.getBatteryCapacity()));
        f.setBatteryLowLevel(validateBatteryLowLevel(body.getBatteryLowLevel()));
        f.normalizeBattery();
        f.setDynamicLocation(body.isDynamicLocation());
        f.setDataEncrypted(body.isDataEncrypted());
        f.setAttributes(validateAttributes(body.getAttributes(), requester));
        f.setTimezone(validateTimezone(body.getTimezone()));

        f = deviceFamilyCache.saveFamily(f);
        log.info("[devices] Device family {} created by {} with scope {}", f.getId(), user.getLogin(), f.getScope());

        auditIntegration.auditLog(
                ModuleCatalog.Modules.DEVICES,
                ActionCatalog.getActionName(ActionCatalog.Actions.AUDIT_FAMILY_CREATION),
                user.getLogin(),
                "Device family {0} ({1}) created with scope {2}",
                new String[]{f.getId(), f.getName(), f.getScope().getValue()}
        );

        return buildResponse(f, true, null);
    }

    // ================================================================================================================
    // UPDATE
    // ================================================================================================================

    /**
     * Update a device family, only the owner or a god admin can do it. Every null field of the body is left
     * unchanged. id, version, owner and creation information can't be changed.
     * Changing the scope applies the same rights as the creation; newly added groups are verified.
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param isGroupAdmin - requester has ROLE_GROUP_ADMIN
     * @param id - family id
     * @param body - update body
     * @param req - request for IP tracing
     * @return the updated family
     * @throws ITParseException - when the body or the id is invalid, or on concurrent modification
     * @throws ITRightException - when the requester is not the owner or cannot use the scope / groups
     * @throws ITNotFoundException - when the family does not exist
     * @throws ITHackerException - when an injection attempt is detected
     */
    public DeviceFamilyResponseItf updateFamily(
            String requester,
            boolean isGodAdmin,
            boolean isGroupAdmin,
            String id,
            DeviceFamilyUpdateBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException, ITHackerException {

        checkId(id);
        if ( body == null ) throw new ITParseException("dev-family-body-required");
        User user = getRequester(requester);
        DeviceFamily f = deviceFamilyCache.getFamily(id);

        // Only the owner or a god admin can modify
        if ( !isGodAdmin && !f.isOwner(user.getLogin()) ) {
            log.warn("[devices] User {} attempted to update device family {} owned by {}", user.getLogin(), id, f.getOwner());
            throw new ITRightException("dev-family-update-forbidden");
        }

        // Scope and sharing, verified only when requested to change
        if ( body.getScope() != null || body.getSharedWith() != null ) {
            DeviceFamilyScope newScope = ( body.getScope() != null ) ? body.getScope() : f.getScope();
            List<String> requestedGroups = body.getSharedWith();
            if ( requestedGroups == null && newScope == DeviceFamilyScope.SHARED && f.getScope() == DeviceFamilyScope.SHARED ) {
                requestedGroups = f.getSharedWith();
            }
            List<String> alreadyShared = ( f.getScope() == DeviceFamilyScope.SHARED ) ? f.getSharedWith() : null;
            ArrayList<String> sharedWith = validateSharing(
                    requester, isGodAdmin, isGroupAdmin, newScope, requestedGroups, alreadyShared, newScope != f.getScope()
            );
            f.setScope(newScope);
            f.setSharedWith(sharedWith);
        }

        if ( body.getName() != null ) f.setName(validateName(body.getName(), requester));
        if ( body.getDescription() != null ) f.setDescription(validateDescription(body.getDescription(), requester));
        if ( body.getIcon() != null ) f.setIcon(validateIcon(body.getIcon(), requester));
        if ( body.getDataStruct() != null ) {
            ArrayList<DevFamilyField> dataStruct = validateDataStruct(body.getDataStruct(), requester);
            checkEncryptionUnchanged(f.getDataStruct(), dataStruct);
            f.setDataStruct(dataStruct);
        }
        if ( body.getDecoder() != null ) f.setDecoder(validateDecoder(body.getDecoder()));
        if ( body.getTags() != null ) f.setTags(validateTags(body.getTags(), requester));
        if ( body.getHierarchy() != null ) f.setHierarchy(validateHierarchy(body.getHierarchy(), requester));
        // Device defaults, they apply to the devices assigned to the family afterward
        if ( body.getBatteryType() != null ) f.setBatteryType(body.getBatteryType());
        if ( body.getBatteryCapacity() != null ) f.setBatteryCapacity(validateBatteryCapacity(body.getBatteryCapacity()));
        if ( body.getBatteryLowLevel() != null ) f.setBatteryLowLevel(validateBatteryLowLevel(body.getBatteryLowLevel()));
        // A mains powered device has no capacity and no low level
        f.normalizeBattery();
        if ( body.getDynamicLocation() != null ) f.setDynamicLocation(body.getDynamicLocation());
        if ( body.getDataEncrypted() != null ) f.setDataEncrypted(body.getDataEncrypted());
        if ( body.getAttributes() != null ) f.setAttributes(validateAttributes(body.getAttributes(), requester));
        if ( body.getTimezone() != null ) f.setTimezone(validateTimezone(body.getTimezone()));

        f.setUpdateOnMs(Now.NowUtcMs());
        f.setUpdateBy(user.getLogin());

        // Optimistic locking protects against a concurrent update between load and save
        try {
            f = deviceFamilyCache.saveFamily(f);
        } catch (OptimisticLockingFailureException x) {
            log.warn("[devices] Concurrent update detected on device family {}", id);
            deviceFamilyCache.flushFamily(id);
            throw new ITParseException("dev-family-update-conflict");
        }
        log.info("[devices] Device family {} updated by {}", id, user.getLogin());

        auditIntegration.auditLog(
                ModuleCatalog.Modules.DEVICES,
                ActionCatalog.getActionName(ActionCatalog.Actions.AUDIT_FAMILY_UPDATE),
                user.getLogin(),
                "Device family {0} ({1}) updated, scope {2}",
                new String[]{f.getId(), f.getName(), f.getScope().getValue()}
        );

        return buildResponse(f, true, null);
    }

    // ================================================================================================================
    // DELETE
    // ================================================================================================================

    /**
     * Delete a device family, only the owner or a god admin can do it. A family still used by devices can't be deleted.
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - family id
     * @param req - request for IP tracing
     * @throws ITParseException - when the id is invalid, the family is in use, or on concurrent modification
     * @throws ITRightException - when the requester is not the owner
     * @throws ITNotFoundException - when the family does not exist
     */
    public void deleteFamily(
            String requester,
            boolean isGodAdmin,
            String id,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        checkId(id);
        User user = getRequester(requester);
        DeviceFamily f = deviceFamilyCache.getFamily(id);

        if ( !isGodAdmin && !f.isOwner(user.getLogin()) ) {
            log.warn("[devices] User {} attempted to delete device family {} owned by {}", user.getLogin(), id, f.getOwner());
            throw new ITRightException("dev-family-delete-forbidden");
        }

        // Devices referring a deleted family would lose their data structure
        if ( devicesRepository.countDevicesByFamilyId(id) > 0 ) {
            throw new ITParseException("dev-family-in-use");
        }

        try {
            deviceFamilyCache.deleteFamily(f);
        } catch (OptimisticLockingFailureException x) {
            log.warn("[devices] Concurrent modification detected on device family {} deletion", id);
            deviceFamilyCache.flushFamily(id);
            throw new ITParseException("dev-family-update-conflict");
        }
        log.info("[devices] Device family {} deleted by {}", id, user.getLogin());

        auditIntegration.auditLog(
                ModuleCatalog.Modules.DEVICES,
                ActionCatalog.getActionName(ActionCatalog.Actions.AUDIT_FAMILY_DELETE),
                user.getLogin(),
                "Device family {0} ({1}) deleted",
                new String[]{f.getId(), f.getName()}
        );
    }

    // ================================================================================================================
    // READ
    // ================================================================================================================

    /**
     * Get a device family the requester can access: public, owned, shared with one of the groups accessible to the
     * requester (sub-groups included), or any family for a god admin.
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - family id
     * @param req - request for IP tracing
     * @return the family
     * @throws ITParseException - when the id is invalid
     * @throws ITRightException - when the requester can't access the family
     * @throws ITNotFoundException - when the family does not exist
     */
    public DeviceFamilyResponseItf getFamily(
            String requester,
            boolean isGodAdmin,
            String id,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        checkId(id);
        User user = getRequester(requester);
        DeviceFamily f = deviceFamilyCache.getFamily(id);

        HashSet<String> accessGroups = getAccessGroups(requester, isGodAdmin);
        if ( !canRead(f, user.getLogin(), accessGroups, isGodAdmin) ) {
            log.warn("[devices] User {} attempted to read device family {} without access", user.getLogin(), id);
            throw new ITRightException("dev-family-read-forbidden");
        }

        return buildResponse(f, isGodAdmin || f.isOwner(user.getLogin()), accessGroups);
    }

    /**
     * Verify the requester can assign a device family as a reference (like a group default family).
     * The rule does not depend on the god admin role, the requester must personally be able to use the family:
     * - public family: always accepted
     * - shared family: accepted when shared with one of the groups accessible to the requester (sub-groups included)
     * - personal family: accepted only when owned by the requester
     * @param requester - login or apikey of the requester
     * @param familyId - device family id
     * @throws ITParseException - when the id format is invalid
     * @throws ITRightException - when the requester is unknown or can't use the family
     * @throws ITNotFoundException - when the family does not exist
     */
    public void checkFamilyAssignable(
            String requester,
            String familyId
    ) throws ITParseException, ITRightException, ITNotFoundException {

        checkId(familyId);
        User user = getRequester(requester);
        DeviceFamily f = deviceFamilyCache.getFamily(familyId);

        boolean allowed = switch ( f.getScope() ) {
            case PUBLIC -> true;
            case PERSONAL -> f.isOwner(user.getLogin());
            // Visibility relies on the groups accessible to the requester, as computed by the users module
            case SHARED -> f.isSharedWithOneOf(getAccessGroups(requester, false));
            case null, default -> false;
        };
        if ( !allowed ) {
            log.warn("[devices] User {} attempted to assign device family {} without access", user.getLogin(), familyId);
            throw new ITRightException("dev-family-assign-forbidden");
        }
    }

    /**
     * Search the device families accessible to the requester, matching the criteria (hierarchy, tags, name, scope).
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN (no visibility restriction)
     * @param body - search criteria, null for no criteria
     * @param req - request for IP tracing
     * @return the requested page of matching families, total is 0 when nothing matches
     * @throws ITParseException - when the criteria are invalid
     * @throws ITRightException - when the requester is unknown
     * @throws ITHackerException - when an injection attempt is detected
     */
    public DeviceFamilyListResponseItf searchFamilies(
            String requester,
            boolean isGodAdmin,
            DeviceFamilySearchBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITHackerException {

        if ( body == null ) body = new DeviceFamilySearchBody();
        if ( body.getPage() < 0 || body.getSize() < 0 ) throw new ITParseException("dev-family-search-invalid");
        if ( body.getScope() == DeviceFamilyScope.UNKNOWN ) throw new ITParseException("dev-family-scope-invalid");
        int size = ( body.getSize() == 0 ) ? devicesConfig.getDevicesFamilySearchDefaultPageSize() : body.getSize();
        size = Math.min(size, devicesConfig.getDevicesFamilySearchMaxPageSize());

        String name = null;
        if ( body.getName() != null && !body.getName().isBlank() ) {
            name = body.getName().trim();
            checkSuspicious(name, requester);
            if ( name.length() > devicesConfig.getDevicesFamilyNameMaxLength() ) throw new ITParseException("dev-family-search-invalid");
        }

        User user = getRequester(requester);
        final HashSet<String> accessGroups = getAccessGroups(requester, isGodAdmin);
        DeviceFamilyFilter filter = new DeviceFamilyFilter(
                user.getLogin(),
                new ArrayList<>(accessGroups),
                isGodAdmin,
                body.getScope(),
                validateToken(body.getVendor(), requester),
                validateToken(body.getType(), requester),
                validateToken(body.getModel(), requester),
                validateToken(body.getVersion(), requester),
                validateTags(body.getTags(), requester),
                name
        );

        DeviceFamilyListResponseItf response = new DeviceFamilyListResponseItf();
        response.setPage(body.getPage());
        response.setSize(size);
        response.setTotal(deviceFamilyRepository.countFamilies(filter));
        response.setFamilies(new ArrayList<>());
        if ( response.getTotal() == 0 ) return response;

        // Map the entities to the light list format, order preserved
        final String login = user.getLogin();
        final ConcurrentHashMap<String, String> groupNames = new ConcurrentHashMap<>();
        List<DeviceFamily> families = deviceFamilyRepository.searchFamilies(filter, body.getPage(), size);
        response.setFamilies(new ArrayList<>(families.parallelStream().map(f -> {
            DeviceFamilyListElementResponseItf e = new DeviceFamilyListElementResponseItf();
            boolean editable = isGodAdmin || f.isOwner(login);
            e.buildFrom(f, editable);
            e.setSharedGroups(buildSharedGroups(f, editable, accessGroups, groupNames));
            return e;
        }).toList()));
        return response;
    }

    /**
     * Get the distinct values of a hierarchy level (vendors, types, models, versions) over the families accessible
     * to the requester, optionally restricted by the other hierarchy levels. Used to build hierarchical search.
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN (no visibility restriction)
     * @param level - hierarchy level to list
     * @param vendor - optional vendor restriction
     * @param type - optional type restriction
     * @param model - optional model restriction
     * @param req - request for IP tracing
     * @return sorted distinct values, empty when none
     * @throws ITParseException - when one of the restrictions is invalid
     * @throws ITRightException - when the requester is unknown
     * @throws ITHackerException - when an injection attempt is detected
     */
    public List<String> getHierarchyValues(
            String requester,
            boolean isGodAdmin,
            DeviceFamilyFilter.HierarchyLevel level,
            String vendor,
            String type,
            String model,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITHackerException {

        User user = getRequester(requester);
        DeviceFamilyFilter filter = new DeviceFamilyFilter(
                user.getLogin(),
                new ArrayList<>(getAccessGroups(requester, isGodAdmin)),
                isGodAdmin,
                null,
                validateToken(vendor, requester),
                validateToken(type, requester),
                validateToken(model, requester),
                null,
                null,
                null
        );
        return deviceFamilyRepository.findDistinctHierarchyValues(level, filter);
    }

    /**
     * Get the distinct tags of the families accessible to the requester (public, owned, shared with one of its
     * groups), optionally restricted to a tag prefix and to hierarchy criteria. Used to help the search.
     * @param requester - login or apikey of the requester
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN (no visibility restriction)
     * @param prefix - optional tag prefix (autocompletion)
     * @param vendor - optional vendor restriction
     * @param type - optional type restriction
     * @param model - optional model restriction
     * @param req - request for IP tracing
     * @return sorted distinct tags, limited in size, empty when none
     * @throws ITParseException - when the prefix or one of the restrictions is invalid
     * @throws ITRightException - when the requester is unknown
     * @throws ITHackerException - when an injection attempt is detected
     */
    public List<String> getTags(
            String requester,
            boolean isGodAdmin,
            String prefix,
            String vendor,
            String type,
            String model,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITHackerException {

        // Prefix follows the tag format, it is used in an anchored regex once quoted
        checkSuspicious(prefix, requester);
        String p = normalizeToken(prefix);
        if ( !p.isEmpty() ) {
            if ( p.length() > devicesConfig.getDevicesFamilyTagMaxLength() ) throw new ITParseException("dev-family-tag-too-long");
            if ( !TOKEN_PATTERN.matcher(p).matches() ) throw new ITParseException("dev-family-tag-invalid");
        }

        User user = getRequester(requester);
        DeviceFamilyFilter filter = new DeviceFamilyFilter(
                user.getLogin(),
                new ArrayList<>(getAccessGroups(requester, isGodAdmin)),
                isGodAdmin,
                null,
                validateToken(vendor, requester),
                validateToken(type, requester),
                validateToken(model, requester),
                null,
                null,
                null
        );
        return deviceFamilyRepository.findDistinctTags(filter, p, devicesConfig.getDevicesFamilyTagsListMax());
    }

    // ================================================================================================================
    // CATALOGS (units, aggregations)
    // ================================================================================================================

    /**
     * Get the list of the units usable in a data field, grouped by category, in display order.
     * Each unit comes with its i18n keys (name and detailed description).
     * @param category - optional category filter (e.g. 'temperature'), null or empty for all categories
     * @return list of categories with their units
     * @throws ITParseException - when the category is not known
     */
    public List<DeviceFamilyUnitCategoryResponseItf> getUnitCatalog(String category) throws ITParseException {

        DeviceFamilyUnitCategory filter = null;
        if ( category != null && !category.isBlank() ) {
            filter = DeviceFamilyUnitCategory.fromValue(category);
            if ( filter == DeviceFamilyUnitCategory.UNKNOWN ) throw new ITParseException("dev-family-unit-cat-invalid");
        }

        // Group the units by category, keeping the enum declaration order
        EnumMap<DeviceFamilyUnitCategory, ArrayList<DeviceFamilyUnitResponseItf>> byCategory = new EnumMap<>(DeviceFamilyUnitCategory.class);
        for ( DeviceFamilyFieldUnit u : DeviceFamilyFieldUnit.values() ) {
            if ( u == DeviceFamilyFieldUnit.UNKNOWN ) continue;
            if ( filter != null && u.getCategory() != filter ) continue;
            DeviceFamilyUnitResponseItf r = new DeviceFamilyUnitResponseItf();
            r.buildFrom(u);
            byCategory.computeIfAbsent(u.getCategory(), k -> new ArrayList<>()).add(r);
        }

        ArrayList<DeviceFamilyUnitCategoryResponseItf> result = new ArrayList<>();
        for ( Map.Entry<DeviceFamilyUnitCategory, ArrayList<DeviceFamilyUnitResponseItf>> e : byCategory.entrySet() ) {
            DeviceFamilyUnitCategoryResponseItf c = new DeviceFamilyUnitCategoryResponseItf();
            c.setCategory(e.getKey());
            c.setSlug(e.getKey().getSlug());
            c.setUnits(e.getValue());
            result.add(c);
        }
        return result;
    }

    /**
     * Get the list of the aggregation types usable in a data field, with their i18n keys (name and detailed
     * description) and their constraints (numeric only, array compatible).
     * @return list of aggregation types, in declaration order
     */
    public List<DeviceFamilyAggregationResponseItf> getAggregationCatalog() {
        ArrayList<DeviceFamilyAggregationResponseItf> result = new ArrayList<>();
        for ( DeviceFamilyAggregation a : DeviceFamilyAggregation.values() ) {
            if ( a == DeviceFamilyAggregation.UNKNOWN ) continue;
            DeviceFamilyAggregationResponseItf r = new DeviceFamilyAggregationResponseItf();
            r.buildFrom(a);
            result.add(r);
        }
        return result;
    }

}
