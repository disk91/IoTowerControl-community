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
import com.disk91.common.interfaces.KeyValues;
import com.disk91.common.tools.GeolocationTools;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITHackerException;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.devices.api.interfaces.*;
import com.disk91.devices.config.ActionCatalog;
import com.disk91.devices.config.DevicesConfig;
import com.disk91.devices.interfaces.DeviceBatType;
import com.disk91.devices.interfaces.DeviceFilter;
import com.disk91.devices.interfaces.DeviceSort;
import com.disk91.devices.interfaces.DeviceRole;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceHistory;
import com.disk91.devices.mdb.entities.sub.DevAttribute;
import com.disk91.devices.mdb.entities.sub.DevGroupAssociated;
import com.disk91.devices.mdb.entities.sub.DevHardwareId;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import com.disk91.devices.mdb.repositories.DevicesHistoryRepository;
import com.disk91.devices.mdb.repositories.DevicesRepository;
import com.disk91.devices.mdb.repositories.DevicesRepositoryCustom;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UsersRolesCache;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Device management: list, search, detail, technical configuration update, associated groups, public id and
 * logical deletion. Rights:
 * - any device role (READ, WRITE, ADMIN, CONFIG) on one of the device groups gives the read access
 * - WRITE gives the access to the hidden attributes values (hide_ / chide_)
 * - ADMIN gives the technical configuration change
 * A master device (target of an instanceOfId) is readable when one of its instances is readable.
 */
@Service
public class DeviceManagementService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DevicesConfig devicesConfig;

    @Autowired
    protected DevicesRepository devicesRepository;

    @Autowired
    protected DevicesHistoryRepository devicesHistoryRepository;

    @Autowired
    protected DeviceCache deviceCache;

    @Autowired
    protected DevicesNwkCache devicesNwkCache;

    @Autowired
    protected DeviceFamilyCache deviceFamilyCache;

    @Autowired
    protected DeviceFamilyService deviceFamilyService;

    @Autowired
    protected DeviceAccessService deviceAccessService;

    @Autowired
    protected UserCommon userCommon;

    @Autowired
    protected AuditIntegration auditIntegration;

    protected static final Pattern ID_PATTERN = Pattern.compile("^[0-9a-fA-F]{24}$");
    protected static final Pattern GROUP_PATTERN = Pattern.compile("^[A-Za-z0-9_\\-]{1,64}$");
    // Virtual (personal) group of a user: user_ followed by the user login (SHA-256, hexadecimal)
    protected static final Pattern VIRTUAL_GROUP_PATTERN = Pattern.compile("^user_[A-Fa-f0-9]{64}$");
    protected static final Pattern VERSION_PATTERN = Pattern.compile("^[A-Za-z0-9_.+:\\- ]{0,64}$");
    protected static final Pattern TAG_PATTERN = Pattern.compile("^[\\p{L}\\p{N}_.:\\- ]{1,64}$");
    protected static final Pattern ATTRIBUTE_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]{1,64}$");
    protected static final int SEARCH_NAME_MAX_LENGTH = 64;
    protected static final int SEARCH_TAGS_MAX = 20;
    protected static final int ROLE_INSTANCES_SCAN_MAX = 20;
    protected static final double ALTITUDE_MIN_M = -1_000;
    protected static final double ALTITUDE_MAX_M = 100_000;
    protected static final double ACCURACY_MAX_M = 1_000_000;
    protected static final int PUBLIC_ID_ATTEMPTS = 5;
    protected static final int LOCATION_FLOOR_MAX_LENGTH = 64;

    // A communication id stays reserved by a device until it is deleted, trashed or recycled
    protected static final List<DeviceState> COMMUNICATION_ID_STATES = Arrays.stream(DeviceState.values())
            .filter(s -> s != DeviceState.DELETED && s != DeviceState.TRASHED && s != DeviceState.RECYCLED)
            .toList();

    // Serialize the modifications of a device inside this instance (read - modify - save)
    private final Object[] deviceLocks = new Object[64];
    {
        for ( int i = 0 ; i < deviceLocks.length ; i++ ) deviceLocks[i] = new Object();
    }

    protected Object lockFor(String deviceId) {
        return deviceLocks[Math.floorMod(deviceId.hashCode(), deviceLocks.length)];
    }

    // ================================================================================================================
    // Helpers
    // ================================================================================================================

    /**
     * Load the requesting user, verifying it is active and registered
     * @param requester - login or apikey
     * @return the user
     * @throws ITRightException - when the user does not exist or is not active
     */
    protected User getRequester(String requester) throws ITRightException {
        try {
            return userCommon.getUser(requester);
        } catch (ITNotFoundException x) {
            log.warn("[devices] Device request from an unknown or inactive user {}", requester);
            throw new ITRightException("dev-device-user-not-found");
        }
    }

    /**
     * Verify the format of a device id
     * @param id - device id
     * @throws ITParseException - when invalid
     */
    protected void checkDeviceId(String id) throws ITParseException {
        if ( id == null || !ID_PATTERN.matcher(id).matches() ) throw new ITParseException("dev-device-invalid-id");
    }

    /**
     * Verify the format of a group shortId, standard group or virtual group of a user (user_ + login)
     * @param groupId - group shortId
     * @throws ITParseException - when invalid
     */
    protected void checkGroupId(String groupId) throws ITParseException {
        if ( groupId == null ) throw new ITParseException("dev-device-group-invalid");
        // The virtual group of a user is longer than a standard group shortId, the rights are verified later
        if ( !GROUP_PATTERN.matcher(groupId).matches() && !VIRTUAL_GROUP_PATTERN.matcher(groupId).matches() ) {
            throw new ITParseException("dev-device-group-invalid");
        }
    }

    /**
     * Detect script / markup / NoSQL operator injection attempts
     * @param value - user input, can be null
     * @param requester - requester for logging
     * @throws ITHackerException - when the input looks like an attack
     */
    protected void checkSuspicious(String value, String requester) throws ITHackerException {
        if ( value != null && DeviceFamilyService.SUSPICIOUS_PATTERN.matcher(value).find() ) {
            log.warn("[devices] Suspicious input detected in device request from {}", requester);
            throw new ITHackerException("dev-device-suspicious-input");
        }
    }

    /**
     * Reuse a device family validator and translate its error slug for the device context
     * @param x - exception raised by the family validator
     * @return the same error with a device slug
     */
    protected ITParseException toDeviceSlug(ITParseException x) {
        String m = ( x.getMessage() != null ) ? x.getMessage() : "";
        return new ITParseException(m.replace("dev-family-", "dev-device-"));
    }

    /**
     * Load a device (copy from the cache)
     * @param id - device id
     * @return the device
     * @throws ITNotFoundException - when not found
     */
    protected Device loadDevice(String id) throws ITNotFoundException {
        try {
            return deviceCache.getDevice(id);
        } catch (ITNotFoundException x) {
            throw new ITNotFoundException("dev-device-not-found");
        }
    }

    /**
     * Compute the roles of the requester on a device. A device without direct role but with a readable instance
     * gives the READ role only (actions always require a direct role).
     * @param access - requester access context (rights decided by the users module)
     * @param d - the device
     * @param instanceIds - ids of known instances of the device, null to search them in the database
     * @return the roles, empty when no access
     */
    protected EnumSet<DeviceRole> getReadRoles(DeviceAccessService.UserDeviceAccess access, Device d, List<String> instanceIds) {
        EnumSet<DeviceRole> roles = deviceAccessService.getDeviceRoles(access, d);
        if ( !roles.isEmpty() ) return roles;

        // Access through one of the instances of this master device
        List<Device> instances = new ArrayList<>();
        if ( instanceIds == null ) {
            instances = devicesRepository.findDevicesByInstanceOfId(d.getId());
        } else {
            for ( String iid : instanceIds ) {
                if ( iid.equals(d.getId()) ) continue;
                try {
                    instances.add(deviceCache.getDevice(iid));
                } catch (ITNotFoundException ignored) {}
                if ( instances.size() >= ROLE_INSTANCES_SCAN_MAX ) break;
            }
        }
        int scanned = 0;
        for ( Device i : instances ) {
            if ( !deviceAccessService.getDeviceRoles(access, i).isEmpty() ) return EnumSet.of(DeviceRole.READ);
            if ( ++scanned >= ROLE_INSTANCES_SCAN_MAX ) break;
        }
        return roles;
    }

    /**
     * Load a device and verify the requester has the ADMIN role on it and the device is not deleted
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @return the device copy to be modified
     * @throws ITNotFoundException - when the device does not exist
     * @throws ITRightException - when the requester is not device admin of the device
     * @throws ITParseException - when the device is deleted
     */
    protected Device loadDeviceForAdmin(String requester, boolean isGodAdmin, String id)
            throws ITNotFoundException, ITRightException, ITParseException {
        Device d = loadDevice(id);
        if ( !deviceAccessService.getDeviceRoles(requester, isGodAdmin, d).contains(DeviceRole.ADMIN) ) {
            log.warn("[devices] User {} attempted to administrate device {} without the device admin role", requester, id);
            throw new ITRightException("dev-device-admin-required");
        }
        if ( d.getDevState() == DeviceState.DELETED ) throw new ITParseException("dev-device-deleted");
        return d;
    }

    /**
     * Get the name of a device family
     * @param familyId - family id, can be null
     * @return the name, empty when not found
     */
    protected String getFamilyName(String familyId) {
        if ( familyId == null || familyId.isEmpty() ) return "";
        try {
            return deviceFamilyCache.getFamily(familyId).getName();
        } catch (ITNotFoundException x) {
            return "";
        }
    }

    /**
     * Build the associated groups list, limited to the groups of the requester
     * @param d - the device
     * @param access - requester access
     * @return the visible groups
     */
    protected ArrayList<DeviceGroupResponseItf> buildGroups(Device d, DeviceAccessService.UserDeviceAccess access) {
        ArrayList<DeviceGroupResponseItf> r = new ArrayList<>();
        if ( d.getAssociatedGroups() == null ) return r;
        for ( DevGroupAssociated ga : d.getAssociatedGroups() ) {
            if ( !deviceAccessService.isGroupVisible(access, ga.getGroupId()) ) continue;
            DeviceGroupResponseItf g = new DeviceGroupResponseItf();
            g.setGroupId(ga.getGroupId());
            String name = deviceAccessService.getGroupName(ga.getGroupId());
            g.setName(( name != null ) ? name : "");
            r.add(g);
        }
        return r;
    }

    /**
     * Build a list element
     * @param d - device to display
     * @param matching - number of matching devices collapsed in this entry
     * @param roles - roles of the requester
     * @param access - requester access
     * @return the list element
     */
    protected DeviceListElementResponseItf buildListElement(
            Device d,
            int matching,
            EnumSet<DeviceRole> roles,
            DeviceAccessService.UserDeviceAccess access
    ) {
        DeviceListElementResponseItf e = new DeviceListElementResponseItf();
        e.setId(d.getId());
        e.setName(d.getName());
        e.setDescription(d.getDescription());
        e.setIcon(d.getIcon());
        e.setFamilyId(d.getFamilyId());
        e.setFamilyName(getFamilyName(d.getFamilyId()));
        e.setDevState(d.getDevState());
        e.setSubState(( d.getSubState() != null ) ? d.getSubState().getSubState() : 0);
        e.setDevStateDateMs(d.getDevStateDateMs());
        e.setLastSeenDateMs(d.getLastSeenDateMs());
        e.setBatteryType(d.getBatteryType());
        e.setBatteryLevel(d.getBatteryLevel());
        e.setBatteryPercent(d.getBatteryPercent());
        e.setBatteryLowLevel(d.getBatteryLowLevel());
        e.setCustomerId(d.getCustomerId());
        e.setTags(( d.getTags() != null ) ? new ArrayList<>(d.getTags()) : new ArrayList<>());
        e.setDataEncrypted(d.isDataEncrypted());
        e.setMatchingInstances(matching);
        e.setAssociatedGroups(buildGroups(d, access));
        e.setRoles(new ArrayList<>(roles));
        e.setFirmwareVersion(d.getFirmwareVersion());
        // Communication ids are never encrypted
        ArrayList<DevAttribute> com = new ArrayList<>();
        if ( d.getCommunicationIds() != null ) for ( DevAttribute a : d.getCommunicationIds() ) com.add(a.clone());
        e.setCommunicationIds(com);
        try {
            e.setLocation(d.getLocation(devicesConfig.getDevicesDataEncryptionKey()));
        } catch (ITParseException x) {
            log.error("[devices] Unable to decrypt the location of device {}: {}", d.getId(), x.getMessage());
            e.setLocation(null);
        }
        return e;
    }

    /**
     * Build the device detail: the device key, the billing periods and the metadata verification date are never
     * returned, the encrypted data are decrypted, the hidden attributes are obfuscated without the WRITE role.
     * @param d - the device
     * @param roles - roles of the requester
     * @param access - requester access
     * @return the device detail
     */
    protected DeviceResponseItf buildResponse(Device d, EnumSet<DeviceRole> roles, DeviceAccessService.UserDeviceAccess access) {
        String devicesKey = devicesConfig.getDevicesDataEncryptionKey();
        DeviceResponseItf r = new DeviceResponseItf();
        r.setId(d.getId());
        r.setInstanceOfId(d.getInstanceOfId());
        r.setPublicId(d.getPublicId());
        ArrayList<DevHardwareId> hw = new ArrayList<>();
        if ( d.getHardwareIds() != null ) for ( DevHardwareId h : d.getHardwareIds() ) hw.add(h.clone());
        r.setHardwareIds(hw);
        r.setNearFieldId(d.getNearFieldId());
        r.setCustomerId(d.getCustomerId());
        r.setDataStreamId(d.getDataStreamId());
        r.setOnboardingId(d.getOnboardingId());
        r.setFamilyId(d.getFamilyId());
        r.setFamilyName(getFamilyName(d.getFamilyId()));
        r.setName(d.getName());
        r.setDescription(d.getDescription());
        r.setIcon(d.getIcon());
        r.setDevState(d.getDevState());
        r.setSubState(( d.getSubState() != null ) ? d.getSubState().getSubState() : 0);
        r.setDevStateDateMs(d.getDevStateDateMs());
        r.setLastSeenDateMs(d.getLastSeenDateMs());
        r.setLastRestartDateMs(d.getLastRestartDateMs());
        r.setFirmwareVersion(d.getFirmwareVersion());
        r.setHardwareVersion(d.getHardwareVersion());
        r.setTags(( d.getTags() != null ) ? new ArrayList<>(d.getTags()) : new ArrayList<>());
        r.setFuotaProtocolId(d.getFuotaProtocolId());
        r.setBatteryType(d.getBatteryType());
        r.setBatteryCapacity(d.getBatteryCapacity());
        r.setBatteryLowLevel(d.getBatteryLowLevel());
        r.setBatteryLevel(d.getBatteryLevel());
        r.setBatteryPercent(d.getBatteryPercent());
        r.setBatteryUpdateMs(d.getBatteryUpdateMs());
        r.setTimezone(d.getTimezone());
        r.setCreationBy(d.getCreationBy());
        r.setCreationOnMs(d.getCreationOnMs());
        r.setUpdatedBy(d.getUpdatedBy());
        r.setUpdatedOnMs(d.getUpdatedOnMs());
        // The billing group is only displayed when it is one of the requester groups
        if ( d.getBillingGroupId() != null && !d.getBillingGroupId().isEmpty()
                && deviceAccessService.isGroupVisible(access, d.getBillingGroupId()) ) {
            r.setBillingGroupId(d.getBillingGroupId());
            String bn = deviceAccessService.getGroupName(d.getBillingGroupId());
            r.setBillingGroupName(( bn != null ) ? bn : "");
        } else {
            r.setBillingGroupId("");
            r.setBillingGroupName("");
        }
        r.setDynamicLocation(d.isDynamicLocation());
        try {
            r.setLocation(d.getLocation(devicesKey));
        } catch (ITParseException x) {
            log.error("[devices] Unable to decrypt the location of device {}: {}", d.getId(), x.getMessage());
            r.setLocation(null);
        }
        r.setDataEncrypted(d.isDataEncrypted());
        ArrayList<DevAttribute> com = new ArrayList<>();
        if ( d.getCommunicationIds() != null ) for ( DevAttribute a : d.getCommunicationIds() ) com.add(a.clone());
        r.setCommunicationIds(com);
        r.setAttributes(d.getClearAttributes(devicesKey, !roles.contains(DeviceRole.WRITE)));
        r.setAssociatedGroups(buildGroups(d, access));
        r.setRoles(new ArrayList<>(roles));
        return r;
    }

    /**
     * Execute a search and build the page, the instances are collapsed into their master device
     * @param filter - rights and criteria
     * @param order - sort field and direction
     * @param page - page number
     * @param size - page size, 0 for the default
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param access - requester access
     * @return the page
     * @throws ITParseException - when the page parameters are invalid
     */
    protected DeviceListResponseItf buildPage(
            DeviceFilter filter,
            DeviceSort.Order order,
            int page,
            int size,
            String requester,
            boolean isGodAdmin,
            DeviceAccessService.UserDeviceAccess access
    ) throws ITParseException {
        if ( page < 0 ) throw new ITParseException("dev-device-page-invalid");
        if ( size < 0 || size > devicesConfig.getDevicesDeviceSearchMaxPageSize() ) throw new ITParseException("dev-device-size-invalid");
        if ( size == 0 ) size = devicesConfig.getDevicesDeviceSearchDefaultPageSize();

        DevicesRepositoryCustom.DeviceRootPage rp = devicesRepository.searchDeviceRoots(filter, order, page, size);

        // Load the devices to display and compute the rights in parallel, order preserved
        List<DeviceListElementResponseItf> elements = rp.roots().parallelStream()
                .map(root -> {
                    Device d = null;
                    try {
                        d = deviceCache.getDevice(root.rootId());
                    } catch (ITNotFoundException x) {
                        // Master device missing, display the first matching instance instead
                        log.warn("[devices] Master device {} not found, displaying its instance", root.rootId());
                        for ( String mid : root.matchedIds() ) {
                            try {
                                d = deviceCache.getDevice(mid);
                                break;
                            } catch (ITNotFoundException ignored) {}
                        }
                    }
                    if ( d == null ) return null;
                    EnumSet<DeviceRole> roles = getReadRoles(access, d, root.matchedIds());
                    return buildListElement(d, root.matchedIds().size(), roles, access);
                })
                .filter(Objects::nonNull)
                .toList();

        DeviceListResponseItf r = new DeviceListResponseItf();
        r.setDevices(new ArrayList<>(elements));
        r.setPage(page);
        r.setSize(size);
        r.setTotal(rp.total());
        return r;
    }

    // ================================================================================================================
    // LIST / SEARCH / GET
    // ================================================================================================================

    /**
     * Parse and verify the sort parameters of a device list
     * @param sort - name (default), lastSeen, batteryLevel or firmwareVersion
     * @param order - asc / desc, empty for the default order of the sort
     * @return the sort and direction
     * @throws ITParseException - when the sort or the order is unknown
     */
    protected DeviceSort.Order parseSort(String sort, String order) throws ITParseException {
        if ( sort != null && !sort.isBlank() && DeviceSort.fromApiName(sort.trim()) == null ) throw new ITParseException("dev-device-sort-invalid");
        DeviceSort.Order o = DeviceSort.Order.parse(sort, order);
        if ( o == null ) throw new ITParseException("dev-device-order-invalid");
        return o;
    }

    /**
     * Verify the requester has the device read role on a group, decided by the users module rights function
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param groupId - group shortId, format already verified
     * @throws ITRightException - when the requester has no device read role on the group
     * @throws ITNotFoundException - when the group does not exist
     */
    protected void checkGroupRead(String requester, boolean isGodAdmin, String groupId)
            throws ITRightException, ITNotFoundException {
        if ( isGodAdmin ) {
            if ( !deviceAccessService.groupExists(groupId) ) throw new ITNotFoundException("dev-device-group-not-found");
            return;
        }
        try {
            userCommon.getUserWithRolesAndGroups(
                    requester,
                    UsersRolesCache.StandardRoles.ROLE_DEVICE_READ.getRoleName(),
                    null,
                    groupId,
                    true
            );
        } catch (ITRightException x) {
            log.warn("[devices] User {} attempted to list the devices of group {} without the device read role", requester, groupId);
            throw new ITRightException("dev-device-group-forbidden");
        } catch (ITNotFoundException x) {
            throw new ITNotFoundException("dev-device-group-not-found");
        }
    }

    /**
     * Get the id and the name of the first devices of a group, sorted by name or by the requested order, to compose a list, with the total
     * number of devices of the group. Same content as the group list (default view): instances replaced by their
     * master device, lost / trashed / deleted devices hidden, sub-groups not included. The requester needs the device
     * read role on the group (users module rights function).
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param groupId - group shortId
     * @param max - max number of devices returned, 1 to devices.device.names.max.size
     * @param sort - name (default), lastSeen, batteryLevel or firmwareVersion
     * @param order - asc / desc, empty for the default order of the sort
     * @param req - request for IP tracing
     * @return the first devices and the total
     * @throws ITParseException - when a parameter is invalid
     * @throws ITRightException - when the requester has no device read role on the group
     * @throws ITNotFoundException - when the group does not exist
     */
    public DeviceNameListResponseItf getGroupDeviceNames(
            String requester,
            boolean isGodAdmin,
            String groupId,
            int max,
            String sort,
            String order,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        checkGroupId(groupId);
        if ( max < 1 || max > devicesConfig.getDevicesDeviceNamesMaxSize() ) throw new ITParseException("dev-device-max-invalid");
        DeviceSort.Order o = parseSort(sort, order);
        getRequester(requester);
        checkGroupRead(requester, isGodAdmin, groupId);

        DeviceFilter filter = new DeviceFilter(false, Set.of(groupId), null, null, null, null, null, null, false);
        DevicesRepositoryCustom.DeviceRootPage p = devicesRepository.searchDeviceRoots(filter, o, 0, max);

        DeviceNameListResponseItf r = new DeviceNameListResponseItf();
        r.setTotal(p.total());
        for ( DevicesRepositoryCustom.DeviceRoot n : p.roots() ) {
            DeviceNameResponseItf e = new DeviceNameResponseItf();
            e.setId(n.rootId());
            e.setName(n.name());
            r.getDevices().add(e);
        }
        return r;
    }

    /**
     * Get a page of the devices of a group. The requester needs the device read role on the group (users module
     * rights function). An instance is replaced by its master device, listed once. This is a default view: the
     * lost, trashed and deleted devices are hidden (use the search with states or allStates to get them).
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param groupId - group shortId
     * @param page - page number starting at 0
     * @param size - page size, 0 for the default
     * @param includeSubGroups - also list the devices of the sub-groups
     * @param sort - name (default), lastSeen, batteryLevel or firmwareVersion
     * @param order - asc / desc, empty for the default order of the sort
     * @param req - request for IP tracing
     * @return the page of devices
     * @throws ITParseException - when a parameter is invalid
     * @throws ITRightException - when the requester has no device read role on the group
     * @throws ITNotFoundException - when the group does not exist
     */
    public DeviceListResponseItf getGroupDevices(
            String requester,
            boolean isGodAdmin,
            String groupId,
            int page,
            int size,
            boolean includeSubGroups,
            String sort,
            String order,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        checkGroupId(groupId);
        DeviceSort.Order o = parseSort(sort, order);
        getRequester(requester);
        checkGroupRead(requester, isGodAdmin, groupId);

        // Each sub-group is verified by the users module, the read role on the head group does not imply it
        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(requester, isGodAdmin);
        Set<String> groups = ( includeSubGroups )
                ? deviceAccessService.expandGroupWithRole(access, groupId, DeviceRole.READ)
                : Set.of(groupId);
        DeviceFilter filter = new DeviceFilter(false, groups, null, null, null, null, null, null, false);
        return buildPage(filter, o, page, size, requester, isGodAdmin, access);
    }

    /**
     * Search the devices in all the groups where the requester has a device role (READ, WRITE, ADMIN, CONFIG), or
     * in a given group. Each entry gives the roles of the requester to display the matching actions.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN, all the devices
     * @param body - criteria, null for none
     * @param req - request for IP tracing
     * @return the page of devices, empty when the requester has no device role
     * @throws ITParseException - when a criteria is invalid
     * @throws ITRightException - when the requester has no device role on the requested group
     * @throws ITNotFoundException - when the requested group does not exist
     * @throws ITHackerException - when an injection attempt is detected
     */
    public DeviceListResponseItf searchDevices(
            String requester,
            boolean isGodAdmin,
            DeviceSearchBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException, ITHackerException {

        if ( body == null ) body = new DeviceSearchBody();
        User user = getRequester(requester);

        // Criteria verification, values are only used as query parameters
        String name = trimOrNull(body.getName());
        if ( name != null ) {
            checkSuspicious(name, requester);
            if ( name.length() > SEARCH_NAME_MAX_LENGTH ) throw new ITParseException("dev-device-search-invalid");
        }
        String anyId = trimOrNull(body.getAnyId());
        if ( anyId != null ) {
            checkSuspicious(anyId, requester);
            if ( anyId.length() > devicesConfig.getDevicesDeviceIdMaxLength() ) throw new ITParseException("dev-device-search-invalid");
        }
        String attrKey = trimOrNull(body.getAttributeKey());
        String attrValue = trimOrNull(body.getAttributeValue());
        if ( attrKey != null && !ATTRIBUTE_KEY_PATTERN.matcher(attrKey).matches() ) throw new ITParseException("dev-device-search-invalid");
        if ( attrValue != null ) {
            if ( attrKey == null ) throw new ITParseException("dev-device-search-invalid");
            checkSuspicious(attrValue, requester);
            if ( attrValue.length() > devicesConfig.getDevicesFamilyAttributeValueMaxLength() ) throw new ITParseException("dev-device-search-invalid");
        }
        ArrayList<String> tags = new ArrayList<>();
        if ( body.getTags() != null ) {
            if ( body.getTags().size() > SEARCH_TAGS_MAX ) throw new ITParseException("dev-device-search-invalid");
            for ( String t : body.getTags() ) {
                String tt = trimOrNull(t);
                if ( tt == null ) continue;
                checkSuspicious(tt, requester);
                if ( !TAG_PATTERN.matcher(tt).matches() ) throw new ITParseException("dev-device-search-invalid");
                tags.add(tt);
            }
        }
        ArrayList<DeviceState> states = new ArrayList<>();
        if ( body.getStates() != null ) {
            for ( DeviceState s : body.getStates() ) {
                if ( s != null && !states.contains(s) ) states.add(s);
            }
        }

        DeviceSort.Order sortOrder = parseSort(body.getSort(), body.getOrder());

        // Groups to search into
        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(requester, isGodAdmin);
        String groupId = trimOrNull(body.getGroupId());
        boolean allAccess = false;
        Set<String> groups;
        if ( groupId != null ) {
            checkGroupId(groupId);
            if ( !deviceAccessService.groupExists(groupId) ) throw new ITNotFoundException("dev-device-group-not-found");
            if ( !isGodAdmin && deviceAccessService.getRolesOnGroup(access, groupId).isEmpty() ) {
                log.warn("[devices] User {} attempted to search the devices of group {} without device role", requester, groupId);
                throw new ITRightException("dev-device-group-forbidden");
            }
            groups = ( body.isIncludeSubGroups() )
                    ? deviceAccessService.expandGroupWithRole(access, groupId, null)
                    : Set.of(groupId);
        } else if ( access.allAccess() ) {
            allAccess = true;
            groups = Set.of();
        } else {
            groups = deviceAccessService.getAccessibleGroups(access);
            if ( groups.isEmpty() ) {
                // No device role anywhere, nothing to search
                DeviceListResponseItf r = new DeviceListResponseItf();
                r.setPage(Math.max(body.getPage(), 0));
                r.setSize(( body.getSize() > 0 ) ? body.getSize() : devicesConfig.getDevicesDeviceSearchDefaultPageSize());
                r.setTotal(0);
                return r;
            }
        }

        DeviceFilter filter = new DeviceFilter(
                allAccess, groups, name, anyId, attrKey, attrValue, states, tags, body.isAllStates()
        );
        return buildPage(filter, sortOrder, body.getPage(), body.getSize(), requester, isGodAdmin, access);
    }

    private static String trimOrNull(String s) {
        if ( s == null ) return null;
        String t = s.trim();
        return ( t.isEmpty() ) ? null : t;
    }

    /**
     * Get the detail of a device; any device role on one of its groups (or on one of its instances) is required
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param req - request for IP tracing
     * @return the device detail
     * @throws ITParseException - when the id is invalid
     * @throws ITRightException - when the requester has no access to the device
     * @throws ITNotFoundException - when the device does not exist
     */
    public DeviceResponseItf getDevice(
            String requester,
            boolean isGodAdmin,
            String id,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {
        checkDeviceId(id);
        User user = getRequester(requester);
        Device d = loadDevice(id);
        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(requester, isGodAdmin);
        EnumSet<DeviceRole> roles = getReadRoles(access, d, null);
        if ( roles.isEmpty() ) {
            log.warn("[devices] User {} attempted to read device {} without access", requester, id);
            throw new ITRightException("dev-device-forbidden");
        }
        return buildResponse(d, roles, access);
    }

    /**
     * Load a device the requester can read, for the other modules (statistics, frames...). The rights are the device
     * read rights (any device role on one of the device groups, decided by the users module, or a readable instance
     * for a master device). A deleted device stays readable.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @return the device (cached object, must not be modified)
     * @throws ITParseException - when the id is invalid
     * @throws ITRightException - when the requester has no access to the device
     * @throws ITNotFoundException - when the device does not exist
     */
    public Device getReadableDevice(
            String requester,
            boolean isGodAdmin,
            String id
    ) throws ITParseException, ITRightException, ITNotFoundException {
        checkDeviceId(id);
        getRequester(requester);
        Device d = loadDevice(id);
        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(requester, isGodAdmin);
        if ( getReadRoles(access, d, null).isEmpty() ) {
            log.warn("[devices] User {} attempted to read device {} without access", requester, id);
            throw new ITRightException("dev-device-forbidden");
        }
        return d;
    }

    /**
     * Get the modification history of a device, the most recent first: who, when and why. The rights are the device
     * read rights (any device role on one of the device groups, decided by the users module, or a readable instance
     * for a master device). The history of a deleted device stays readable.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param page - page number starting at 0
     * @param size - page size, 0 for the default
     * @param req - request for IP tracing
     * @return the page of history entries
     * @throws ITParseException - when a parameter is invalid
     * @throws ITRightException - when the requester has no access to the device
     * @throws ITNotFoundException - when the device does not exist
     */
    public DeviceHistoryResponseItf getDeviceHistory(
            String requester,
            boolean isGodAdmin,
            String id,
            int page,
            int size,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {
        checkDeviceId(id);
        if ( page < 0 ) throw new ITParseException("dev-device-page-invalid");
        if ( size < 0 || size > devicesConfig.getDevicesDeviceSearchMaxPageSize() ) throw new ITParseException("dev-device-size-invalid");
        if ( size == 0 ) size = devicesConfig.getDevicesDeviceSearchDefaultPageSize();

        User user = getRequester(requester);
        Device d = loadDevice(id);
        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(requester, isGodAdmin);
        if ( getReadRoles(access, d, null).isEmpty() ) {
            log.warn("[devices] User {} attempted to read the history of device {} without access", requester, id);
            throw new ITRightException("dev-device-forbidden");
        }

        // Only who / when / why are read from the snapshots
        List<DeviceHistory> entries = devicesHistoryRepository.findHistoryEntriesByDevId(
                d.getId(),
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("dateMs"), Sort.Order.desc("_id")))
        );
        DeviceHistoryResponseItf r = new DeviceHistoryResponseItf();
        for ( DeviceHistory h : entries ) {
            r.getEntries().add(DeviceHistoryEntryResponseItf.build(h, user.getLogin()));
        }
        r.setPage(page);
        r.setSize(size);
        r.setTotal(devicesHistoryRepository.countDeviceHistoriesByDevId(d.getId()));
        return r;
    }

    // ================================================================================================================
    // UPDATE
    // ================================================================================================================

    /**
     * Verify an identifier (near field id, customer id, onboarding id, hardware id...)
     * @param value - raw value
     * @param slug - error slug
     * @param requester - requester for logging
     * @return the trimmed value, empty when blank
     * @throws ITParseException - when too long or with control characters
     * @throws ITHackerException - when an injection attempt is detected
     */
    protected String validateIdentifier(String value, String slug, String requester) throws ITParseException, ITHackerException {
        String v = value.trim();
        checkSuspicious(v, requester);
        if ( v.length() > devicesConfig.getDevicesDeviceIdMaxLength()
                || DeviceFamilyService.CONTROL_CHARS.matcher(v).find() || v.contains("\n") || v.contains("\t") ) {
            throw new ITParseException(slug);
        }
        return v;
    }

    /**
     * Verify a version like value (firmware, hardware, fuota protocol)
     * @param value - raw value
     * @param slug - error slug
     * @return the trimmed value
     * @throws ITParseException - when invalid
     */
    protected String validateVersion(String value, String slug) throws ITParseException {
        String v = value.trim();
        if ( !VERSION_PATTERN.matcher(v).matches() ) throw new ITParseException(slug);
        return v;
    }

    /**
     * Verify the hardware ids
     * @param ids - raw list
     * @param requester - requester for logging
     * @return the normalized list
     * @throws ITParseException - when invalid or too many
     * @throws ITHackerException - when an injection attempt is detected
     */
    protected ArrayList<DevHardwareId> validateHardwareIds(List<DevHardwareId> ids, String requester)
            throws ITParseException, ITHackerException {
        ArrayList<DevHardwareId> r = new ArrayList<>();
        if ( ids.size() > devicesConfig.getDevicesDeviceHardwareIdsMax() ) throw new ITParseException("dev-device-hwid-too-many");
        HashSet<String> seen = new HashSet<>();
        for ( DevHardwareId h : ids ) {
            if ( h == null || h.getType() == null || h.getId() == null ) throw new ITParseException("dev-device-hwid-invalid");
            String type = h.getType().trim();
            if ( !ATTRIBUTE_KEY_PATTERN.matcher(type).matches() ) throw new ITParseException("dev-device-hwid-invalid");
            String hid = validateIdentifier(h.getId(), "dev-device-hwid-invalid", requester);
            if ( hid.isEmpty() ) throw new ITParseException("dev-device-hwid-invalid");
            if ( !seen.add(type + "\u0000" + hid) ) throw new ITParseException("dev-device-hwid-dup");
            r.add(DevHardwareId.newDevHardwareId(type, hid));
        }
        return r;
    }

    /**
     * Verify the attributes of a device. A hidden value returned obfuscated (********) keeps the stored value, an
     * encrypted value marker is refused.
     * @param attributes - raw attributes with clear values
     * @param current - current clear attributes of the device
     * @param requester - requester for logging
     * @return the clear attributes to store
     * @throws ITParseException - when an attribute is invalid
     * @throws ITHackerException - when an injection attempt is detected
     */
    protected ArrayList<DevAttribute> validateDeviceAttributes(
            List<DevAttribute> attributes,
            List<DevAttribute> current,
            String requester
    ) throws ITParseException, ITHackerException {
        ArrayList<DevAttribute> r;
        try {
            r = deviceFamilyService.validateAttributes(attributes, requester);
        } catch (ITParseException x) {
            throw toDeviceSlug(x);
        }
        for ( DevAttribute a : r ) {
            for ( KeyValues kv : a.getParams() ) {
                boolean obfuscated = Device.isHiddenAttributeKey(kv.getKey())
                        && kv.getValues().size() == 1
                        && Device.HIDDEN_ATTRIBUTE_VALUE.equals(kv.getValues().getFirst());
                if ( obfuscated ) {
                    // Keep the stored value of this hidden key, the requester has not seen it
                    List<String> previous = null;
                    try {
                        previous = DevAttribute.getByTypeAndKey(current, a.getType(), kv.getKey());
                    } catch (ITNotFoundException ignored) {}
                    if ( previous == null ) throw new ITParseException("dev-device-attr-value-invalid");
                    kv.setValues(new ArrayList<>(previous));
                    continue;
                }
                for ( String v : kv.getValues() ) {
                    if ( v.startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX) ) throw new ITParseException("dev-device-attr-value-invalid");
                }
            }
        }
        return r;
    }

    /**
     * Verify the communication ids: format, and every value not used by another device still in service
     * @param ids - raw communication ids
     * @param deviceId - the device being updated
     * @param requester - requester for logging
     * @return the normalized communication ids
     * @throws ITParseException - when invalid or already used
     * @throws ITHackerException - when an injection attempt is detected
     */
    protected ArrayList<DevAttribute> validateCommunicationIds(List<DevAttribute> ids, String deviceId, String requester)
            throws ITParseException, ITHackerException {
        ArrayList<DevAttribute> r;
        try {
            r = deviceFamilyService.validateAttributes(ids, requester);
        } catch (ITParseException x) {
            String m = ( x.getMessage() != null ) ? x.getMessage() : "";
            throw new ITParseException(m.replace("dev-family-attr-", "dev-device-comid-"));
        }
        for ( DevAttribute a : r ) {
            for ( KeyValues kv : a.getParams() ) {
                for ( String v : kv.getValues() ) {
                    if ( v.isEmpty() ) throw new ITParseException("dev-device-comid-value-invalid");
                    List<Device> others = devicesRepository.findDevicesByCommunicationIdTypeAndParamAndStates(
                            a.getType(), kv.getKey(), v, COMMUNICATION_ID_STATES
                    );
                    for ( Device o : others ) {
                        if ( !o.getId().equals(deviceId) ) {
                            log.warn("[devices] Communication id {}:{} requested by {} already used by device {}", a.getType(), kv.getKey(), requester, o.getId());
                            throw new ITParseException("dev-device-comid-used");
                        }
                    }
                }
            }
        }
        return r;
    }

    /**
     * Update the technical configuration of a device, the requester must have the device admin role on one of the
     * device groups. Every null field is left unchanged, lists replace the existing value. All the fields are
     * verified before any change. Changing the data encryption converts the device structure (location, attributes)
     * but not the data already stored in the data module.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param body - changes
     * @param req - request for IP tracing
     * @return the updated device
     * @throws ITParseException - when a field is invalid, the device is deleted, or the conversion fails
     * @throws ITRightException - when the requester is not device admin, can't use the family or the billing group
     * @throws ITNotFoundException - when the device or the family does not exist
     * @throws ITHackerException - when an injection attempt is detected
     */
    public DeviceResponseItf updateDevice(
            String requester,
            boolean isGodAdmin,
            String id,
            DeviceUpdateBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException, ITHackerException {

        checkDeviceId(id);
        if ( body == null ) throw new ITParseException("dev-device-body-required");
        User user = getRequester(requester);
        String devicesKey = devicesConfig.getDevicesDataEncryptionKey();

        synchronized (lockFor(id)) {
            Device d = loadDeviceForAdmin(requester, isGodAdmin, id);
            ArrayList<String> changes = new ArrayList<>();

            // ---- Verify everything before modifying the device
            ArrayList<DevHardwareId> hardwareIds = ( body.getHardwareIds() != null ) ? validateHardwareIds(body.getHardwareIds(), requester) : null;
            String nearFieldId = ( body.getNearFieldId() != null ) ? validateIdentifier(body.getNearFieldId(), "dev-device-nfid-invalid", requester) : null;
            String customerId = ( body.getCustomerId() != null ) ? validateIdentifier(body.getCustomerId(), "dev-device-custid-invalid", requester) : null;
            String onboardingId = ( body.getOnboardingId() != null ) ? validateIdentifier(body.getOnboardingId(), "dev-device-onbid-invalid", requester) : null;

            String familyId = null;
            if ( body.getFamilyId() != null ) {
                familyId = body.getFamilyId().trim();
                if ( !familyId.isEmpty() && !familyId.equals(d.getFamilyId()) ) {
                    // The new family must be accessible to the requester, defaults are not applied again
                    if ( isGodAdmin ) {
                        checkDeviceIdFormat(familyId, "dev-family-invalid-id");
                        deviceFamilyCache.getFamily(familyId);
                    } else {
                        deviceFamilyService.checkFamilyAssignable(requester, familyId);
                    }
                }
            }

            String name = null;
            if ( body.getName() != null ) {
                name = body.getName().trim();
                checkSuspicious(name, requester);
                if ( name.isEmpty() ) throw new ITParseException("dev-device-name-required");
                if ( name.length() > devicesConfig.getDevicesFamilyNameMaxLength() ) throw new ITParseException("dev-device-name-too-long");
                if ( DeviceFamilyService.CONTROL_CHARS.matcher(name).find() || name.contains("\n") ) throw new ITParseException("dev-device-name-invalid");
            }
            String description = null;
            if ( body.getDescription() != null ) {
                description = body.getDescription().trim();
                checkSuspicious(description, requester);
                if ( description.length() > devicesConfig.getDevicesFamilyDescriptionMaxLength() ) throw new ITParseException("dev-device-desc-too-long");
                if ( DeviceFamilyService.CONTROL_CHARS.matcher(description).find() ) throw new ITParseException("dev-device-desc-invalid");
            }
            String icon = null;
            if ( body.getIcon() != null ) {
                // Same catalog as the families, no restriction on the value except the XSS protection
                icon = body.getIcon().trim();
                checkSuspicious(icon, requester);
                if ( icon.length() > devicesConfig.getDevicesFamilyIconMaxLength() || !DeviceFamilyService.ICON_PATTERN.matcher(icon).matches() ) {
                    throw new ITParseException("dev-device-icon-invalid");
                }
            }
            String firmware = ( body.getFirmwareVersion() != null ) ? validateVersion(body.getFirmwareVersion(), "dev-device-fw-invalid") : null;
            String hardware = ( body.getHardwareVersion() != null ) ? validateVersion(body.getHardwareVersion(), "dev-device-hw-invalid") : null;
            String fuota = ( body.getFuotaProtocolId() != null ) ? validateVersion(body.getFuotaProtocolId(), "dev-device-fuota-invalid") : null;

            Integer batteryCapacity = null;
            Integer batteryLowLevel = null;
            String timezone = null;
            try {
                if ( body.getBatteryCapacity() != null ) batteryCapacity = deviceFamilyService.validateBatteryCapacity(body.getBatteryCapacity());
                if ( body.getBatteryLowLevel() != null ) batteryLowLevel = deviceFamilyService.validateBatteryLowLevel(body.getBatteryLowLevel());
                if ( body.getTimezone() != null ) timezone = deviceFamilyService.validateTimezone(body.getTimezone());
            } catch (ITParseException x) {
                throw toDeviceSlug(x);
            }

            String billingGroupId = null;
            if ( body.getBillingGroupId() != null ) {
                billingGroupId = body.getBillingGroupId().trim();
                String currentBilling = ( d.getBillingGroupId() != null ) ? d.getBillingGroupId() : "";
                if ( !billingGroupId.isEmpty() && !billingGroupId.equals(currentBilling) ) {
                    checkGroupId(billingGroupId);
                    if ( !deviceAccessService.groupExists(billingGroupId) ) throw new ITNotFoundException("dev-device-group-not-found");
                    if ( !deviceAccessService.isGroupAdmin(requester, isGodAdmin, billingGroupId) ) {
                        log.warn("[devices] User {} attempted to set billing group {} without group admin role", requester, billingGroupId);
                        throw new ITRightException("dev-device-billing-forbidden");
                    }
                }
            }

            boolean dynamicLocation = ( body.getDynamicLocation() != null ) ? body.getDynamicLocation() : d.isDynamicLocation();
            DeviceLocationBody location = body.getLocation();
            if ( location != null ) {
                if ( dynamicLocation ) throw new ITParseException("dev-device-location-dynamic");
                if ( Double.isNaN(location.getLatitude()) || Double.isNaN(location.getLongitude())
                        || location.getLatitude() < -90 || location.getLatitude() > 90
                        || location.getLongitude() < -180 || location.getLongitude() > 180
                        || !GeolocationTools.isAValidCoordinate(location.getLatitude(), location.getLongitude())
                        || Double.isNaN(location.getAltitude()) || location.getAltitude() < ALTITUDE_MIN_M || location.getAltitude() > ALTITUDE_MAX_M
                        || Double.isNaN(location.getAccuracy()) || location.getAccuracy() < 0 || location.getAccuracy() > ACCURACY_MAX_M
                ) {
                    throw new ITParseException("dev-device-location-invalid");
                }
            }
            // Location context: floor and referential (building, site, custom map), free text
            String floor = null;
            String referential = null;
            if ( location != null ) {
                floor = ( location.getFloor() != null ) ? location.getFloor().trim() : "";
                checkSuspicious(floor, requester);
                if ( floor.length() > LOCATION_FLOOR_MAX_LENGTH || DeviceFamilyService.CONTROL_CHARS.matcher(floor).find()
                        || floor.contains("\n") || floor.contains("\t") || floor.startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX) ) {
                    throw new ITParseException("dev-device-floor-invalid");
                }
                referential = ( location.getReferential() != null ) ? location.getReferential().trim() : "";
                checkSuspicious(referential, requester);
                if ( referential.length() > devicesConfig.getDevicesDeviceIdMaxLength() || DeviceFamilyService.CONTROL_CHARS.matcher(referential).find()
                        || referential.contains("\n") || referential.contains("\t") || referential.startsWith(Device.ENCRYPTED_ATTRIBUTE_PREFIX) ) {
                    throw new ITParseException("dev-device-referential-invalid");
                }
            }

            boolean switchEncryption = body.getDataEncrypted() != null && body.getDataEncrypted() != d.isDataEncrypted();
            if ( switchEncryption && (devicesKey == null || devicesKey.isEmpty()) ) throw new ITParseException("dev-device-encrypt-no-key");

            ArrayList<DevAttribute> attributes = null;
            if ( body.getAttributes() != null ) {
                attributes = validateDeviceAttributes(body.getAttributes(), d.getClearAttributes(devicesKey, false), requester);
            }
            ArrayList<DevAttribute> communicationIds = null;
            if ( body.getCommunicationIds() != null ) {
                communicationIds = validateCommunicationIds(body.getCommunicationIds(), d.getId(), requester);
            }

            // ---- Apply, the device is a copy: nothing is saved when a step fails
            long now = Now.NowUtcMs();
            if ( switchEncryption ) {
                d.switchDataEncryption(body.getDataEncrypted(), devicesKey);
                changes.add("dataEncrypted");
            }
            if ( attributes != null ) {
                d.setClearAttributes(attributes, devicesKey);
                changes.add("attributes");
            }
            if ( body.getDynamicLocation() != null && body.getDynamicLocation() != d.isDynamicLocation() ) {
                d.setDynamicLocation(body.getDynamicLocation());
                changes.add("dynamicLocation");
            }
            if ( location != null ) {
                if ( !d.updateLocation(location.getLatitude(), location.getLongitude(), location.getAltitude(), location.getAccuracy(), now, devicesKey) ) {
                    throw new ITParseException("dev-device-location-invalid");
                }
                // Floor and referential are encrypted with the device key when the device data are encrypted
                d.setLocationContext(floor, referential, devicesKey);
                changes.add("location");
            }
            if ( hardwareIds != null ) { d.setHardwareIds(hardwareIds); changes.add("hardwareIds"); }
            if ( nearFieldId != null && !nearFieldId.equals(d.getNearFieldId()) ) { d.setNearFieldId(nearFieldId); changes.add("nearFieldId"); }
            if ( customerId != null && !customerId.equals(d.getCustomerId()) ) { d.setCustomerId(customerId); changes.add("customerId"); }
            if ( onboardingId != null && !onboardingId.equals(d.getOnboardingId()) ) { d.setOnboardingId(onboardingId); changes.add("onboardingId"); }
            if ( familyId != null && !familyId.equals(d.getFamilyId()) ) { d.setFamilyId(familyId); changes.add("familyId"); }
            if ( name != null && !name.equals(d.getName()) ) { d.setName(name); changes.add("name"); }
            if ( description != null && !description.equals(d.getDescription()) ) { d.setDescription(description); changes.add("description"); }
            if ( icon != null && !icon.equals(d.getIcon()) ) { d.setIcon(icon); changes.add("icon"); }
            if ( firmware != null && !firmware.equals(d.getFirmwareVersion()) ) { d.setFirmwareVersion(firmware); changes.add("firmwareVersion"); }
            if ( hardware != null && !hardware.equals(d.getHardwareVersion()) ) { d.setHardwareVersion(hardware); changes.add("hardwareVersion"); }
            if ( fuota != null && !fuota.equals(d.getFuotaProtocolId()) ) { d.setFuotaProtocolId(fuota); changes.add("fuotaProtocolId"); }
            DeviceBatType previousBatteryType = d.getBatteryType();
            if ( body.getBatteryType() != null && body.getBatteryType() != d.getBatteryType() ) { d.setBatteryType(body.getBatteryType()); changes.add("batteryType"); }
            // A mains powered device has no battery: 100%, no voltage, capacity or low level, the values sent are ignored
            boolean mains = d.isMainsPowered();
            if ( !mains && batteryCapacity != null && batteryCapacity != d.getBatteryCapacity() ) { d.setBatteryCapacity(batteryCapacity); changes.add("batteryCapacity"); }
            if ( !mains && batteryLowLevel != null && batteryLowLevel != d.getBatteryLowLevel() ) { d.setBatteryLowLevel(batteryLowLevel); changes.add("batteryLowLevel"); }
            if ( d.normalizeBattery(( previousBatteryType != d.getBatteryType() ) ? previousBatteryType : null) ) changes.add("batteryState");
            if ( timezone != null && !timezone.equals(d.getTimezone()) ) { d.setTimezone(timezone); changes.add("timezone"); }
            if ( billingGroupId != null && !billingGroupId.equals(( d.getBillingGroupId() != null ) ? d.getBillingGroupId() : "") ) {
                d.setBillingGroupId(billingGroupId);
                changes.add("billingGroupId");
            }
            if ( communicationIds != null ) { d.setCommunicationIds(communicationIds); changes.add("communicationIds"); }

            DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(requester, isGodAdmin);
            EnumSet<DeviceRole> roles = deviceAccessService.getDeviceRoles(access, d);
            if ( changes.isEmpty() ) return buildResponse(d, roles, access);

            d.setUpdatedBy(user.getLogin());
            d.setUpdatedOnMs(now);
            deviceCache.saveDevice(d, ( communicationIds != null ) ? DeviceHistoryReason.DEVICE_COMMUNICATION_CHANGE : DeviceHistoryReason.DEVICE_UPDATE);
            // The network id cache links the communication ids to the device, it must be rebuilt
            if ( communicationIds != null ) devicesNwkCache.flushDevice(d.getId());
            log.info("[devices] Device {} updated by {} ({})", id, user.getLogin(), String.join(",", changes));

            // Only the field names are traced, never the values (possibly encrypted data)
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.DEVICES,
                    ActionCatalog.getActionName(ActionCatalog.Actions.AUDIT_DEVICE_UPDATE),
                    user.getLogin(),
                    "Device {0} updated, fields {1}",
                    new String[]{d.getId(), String.join(",", changes)}
            );
            return buildResponse(d, roles, access);
        }
    }

    /**
     * Verify an id format with a given slug
     * @param id - id to verify
     * @param slug - error slug
     * @throws ITParseException - when invalid
     */
    protected void checkDeviceIdFormat(String id, String slug) throws ITParseException {
        if ( id == null || !ID_PATTERN.matcher(id).matches() ) throw new ITParseException(slug);
    }

    /**
     * Generate a new public id for the device (8 random bytes in hex), the previous one is revoked. Device admin
     * role required.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param req - request for IP tracing
     * @return the generated public id
     * @throws ITParseException - when the id is invalid, the device deleted or no unique id can be generated
     * @throws ITRightException - when the requester is not device admin
     * @throws ITNotFoundException - when the device does not exist
     */
    public DevicePublicIdResponseItf generatePublicId(
            String requester,
            boolean isGodAdmin,
            String id,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {
        checkDeviceId(id);
        User user = getRequester(requester);
        synchronized (lockFor(id)) {
            Device d = loadDeviceForAdmin(requester, isGodAdmin, id);
            String publicId = null;
            for ( int i = 0 ; i < PUBLIC_ID_ATTEMPTS ; i++ ) {
                String candidate = d.generatePublicId();
                if ( devicesRepository.findOneDeviceByPublicId(candidate) == null ) {
                    publicId = candidate;
                    break;
                }
            }
            if ( publicId == null ) {
                log.error("[devices] Unable to generate a unique public id for device {}", id);
                throw new ITParseException("dev-device-publicid-failed");
            }
            d.setUpdatedBy(user.getLogin());
            d.setUpdatedOnMs(Now.NowUtcMs());
            deviceCache.saveDevice(d, DeviceHistoryReason.DEVICE_UPDATE);
            log.info("[devices] Device {} public id regenerated by {}", id, user.getLogin());
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.DEVICES,
                    ActionCatalog.getActionName(ActionCatalog.Actions.AUDIT_DEVICE_PUBLICID),
                    user.getLogin(),
                    "Device {0} public id regenerated",
                    new String[]{d.getId()}
            );
            DevicePublicIdResponseItf r = new DevicePublicIdResponseItf();
            r.setPublicId(publicId);
            return r;
        }
    }

    /**
     * Add and remove associated groups (danger zone). The requester needs the device admin role on the device and
     * the group admin or local group admin role on each group added or removed. A device keeps at least one group.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param body - groups to add and to remove
     * @param req - request for IP tracing
     * @return the updated device
     * @throws ITParseException - when the request is invalid, the device deleted or would have no group
     * @throws ITRightException - when the requester is not device admin or not admin of one of the groups
     * @throws ITNotFoundException - when the device or one of the groups does not exist
     */
    public DeviceResponseItf updateDeviceGroups(
            String requester,
            boolean isGodAdmin,
            String id,
            DeviceGroupsUpdateBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        checkDeviceId(id);
        if ( body == null ) throw new ITParseException("dev-device-groups-empty");
        List<String> add = ( body.getAdd() != null ) ? body.getAdd() : List.of();
        List<String> remove = ( body.getRemove() != null ) ? body.getRemove() : List.of();
        if ( add.isEmpty() && remove.isEmpty() ) throw new ITParseException("dev-device-groups-empty");
        int max = devicesConfig.getDevicesDeviceGroupsMax();
        if ( add.size() > max || remove.size() > max ) throw new ITParseException("dev-device-groups-too-many");
        User user = getRequester(requester);

        // Verify the groups and the group admin rights first
        LinkedHashSet<String> toAdd = new LinkedHashSet<>();
        LinkedHashSet<String> toRemove = new LinkedHashSet<>();
        for ( String g : add ) { checkGroupId(g); toAdd.add(g); }
        for ( String g : remove ) { checkGroupId(g); toRemove.add(g); }
        for ( String g : toAdd ) {
            if ( toRemove.contains(g) ) throw new ITParseException("dev-device-groups-conflict");
        }
        for ( String g : toAdd ) {
            if ( !deviceAccessService.groupExists(g) ) throw new ITNotFoundException("dev-device-group-not-found");
        }
        LinkedHashSet<String> all = new LinkedHashSet<>(toAdd);
        all.addAll(toRemove);
        for ( String g : all ) {
            if ( !deviceAccessService.isGroupAdmin(requester, isGodAdmin, g) ) {
                log.warn("[devices] User {} attempted to change the association of device {} with group {} without group admin role", requester, id, g);
                throw new ITRightException("dev-device-grp-admin-required");
            }
        }

        synchronized (lockFor(id)) {
            Device d = loadDeviceForAdmin(requester, isGodAdmin, id);
            ArrayList<DevGroupAssociated> groups = new ArrayList<>();
            boolean changed = false;
            if ( d.getAssociatedGroups() != null ) {
                for ( DevGroupAssociated ga : d.getAssociatedGroups() ) {
                    if ( toRemove.contains(ga.getGroupId()) ) {
                        changed = true;
                        continue;
                    }
                    groups.add(ga);
                }
            }
            for ( String g : toAdd ) {
                if ( groups.stream().noneMatch(ga -> g.equals(ga.getGroupId())) ) {
                    groups.add(DevGroupAssociated.newGroupAssociated(g));
                    changed = true;
                }
            }
            if ( groups.isEmpty() ) throw new ITParseException("dev-device-groups-last");
            if ( groups.size() > max ) throw new ITParseException("dev-device-groups-too-many");

            if ( changed ) {
                d.setAssociatedGroups(groups);
                d.setUpdatedBy(user.getLogin());
                d.setUpdatedOnMs(Now.NowUtcMs());
                deviceCache.saveDevice(d, DeviceHistoryReason.DEVICE_GROUP_CHANGE);
                log.info("[devices] Device {} groups changed by {}", id, user.getLogin());
                auditIntegration.auditLog(
                        ModuleCatalog.Modules.DEVICES,
                        ActionCatalog.getActionName(ActionCatalog.Actions.AUDIT_DEVICE_GROUPS),
                        user.getLogin(),
                        "Device {0} groups changed, added {1}, removed {2}",
                        new String[]{d.getId(), String.join(",", toAdd), String.join(",", toRemove)}
                );
            }
            // The requester may have lost its access with the removal
            DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(requester, isGodAdmin);
            return buildResponse(d, deviceAccessService.getDeviceRoles(access, d), access);
        }
    }

    // ================================================================================================================
    // DELETE
    // ================================================================================================================

    /**
     * Logical deletion of a device: the state becomes DELETED, the device is hidden from the default searches and no
     * more found by its communication ids. The device and its history are kept. Device admin role required.
     * @param requester - login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param id - device id
     * @param req - request for IP tracing
     * @throws ITParseException - when the id is invalid or the device already deleted
     * @throws ITRightException - when the requester is not device admin
     * @throws ITNotFoundException - when the device does not exist
     */
    public void deleteDevice(
            String requester,
            boolean isGodAdmin,
            String id,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {
        checkDeviceId(id);
        User user = getRequester(requester);
        synchronized (lockFor(id)) {
            Device d;
            try {
                d = loadDeviceForAdmin(requester, isGodAdmin, id);
            } catch (ITParseException x) {
                throw new ITParseException("dev-device-already-deleted");
            }
            long now = Now.NowUtcMs();
            d.setDevState(DeviceState.DELETED);
            d.setDevStateDateMs(now);
            d.setUpdatedBy(user.getLogin());
            d.setUpdatedOnMs(now);
            deviceCache.saveDevice(d, DeviceHistoryReason.DEVICE_DELETION);
            devicesNwkCache.flushDevice(d.getId());
            log.info("[devices] Device {} deleted by {}", id, user.getLogin());
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.DEVICES,
                    ActionCatalog.getActionName(ActionCatalog.Actions.AUDIT_DEVICE_DELETE),
                    user.getLogin(),
                    "Device {0} ({1}) logically deleted",
                    new String[]{d.getId(), d.getName()}
            );
        }
    }
}
