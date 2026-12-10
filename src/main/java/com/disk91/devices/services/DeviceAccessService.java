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

import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.devices.interfaces.DeviceRole;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.sub.DevGroupAssociated;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.groups.services.GroupsServices;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.groups.tools.GroupsHierarchySimplified;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UserGroupRolesService;
import com.disk91.users.services.UsersRolesCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Device rights of a user. Every right decision relies on the users module rights function
 * (UserCommon.getUserWithRolesAndGroups: group hierarchy, ACLs, API keys); this service never computes a right from
 * the user roles, groups or ACLs. The groups to submit to the users module come from the users module too
 * (UserGroupRolesService.getAvailableGroups: groups and ACL groups of the user or of the API key, with their
 * sub-groups); the answers are memorized during a request.
 */
@Service
public class DeviceAccessService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected GroupsServices groupsServices;

    @Autowired
    protected UserCommon userCommon;

    @Autowired
    protected UserGroupRolesService userGroupRolesService;

    /**
     * Access context of a requester for one request: the answers of the users module are memorized per group to avoid
     * repeated verifications when building lists. Never kept between requests (rights can change).
     */
    public static final class UserDeviceAccess {
        private final String login;
        private final boolean allAccess;
        private final ConcurrentHashMap<String, EnumSet<DeviceRole>> rolesByGroup = new ConcurrentHashMap<>();
        private final ConcurrentHashMap<String, Boolean> visibleByGroup = new ConcurrentHashMap<>();

        /**
         * @param login - requester login or apikey
         * @param allAccess - god admin, every device with every role
         */
        public UserDeviceAccess(String login, boolean allAccess) {
            this.login = login;
            this.allAccess = allAccess;
        }

        public String login() {
            return login;
        }

        public boolean allAccess() {
            return allAccess;
        }
    }

    /**
     * Build the access context of a requester, no right is computed here
     * @param login - the requester login, can be an API key
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @return the access context
     */
    public UserDeviceAccess getUserAccess(String login, boolean isGodAdmin) {
        return new UserDeviceAccess(login, isGodAdmin);
    }

    /**
     * Get the device roles of the requester on a group, decided by the users module, memorized in the access context
     * @param access - access context
     * @param groupId - group shortId
     * @return the device roles, empty when none or when the group does not exist
     */
    public EnumSet<DeviceRole> getRolesOnGroup(UserDeviceAccess access, String groupId) {
        if ( groupId == null || groupId.isEmpty() ) return EnumSet.noneOf(DeviceRole.class);
        if ( access.allAccess() ) {
            return groupExists(groupId) ? EnumSet.allOf(DeviceRole.class) : EnumSet.noneOf(DeviceRole.class);
        }
        EnumSet<DeviceRole> r = access.rolesByGroup.computeIfAbsent(groupId, g -> {
            EnumSet<DeviceRole> roles = EnumSet.noneOf(DeviceRole.class);
            for ( DeviceRole role : DeviceRole.values() ) {
                if ( hasRoleOnGroup(access.login(), role.getRoleName(), null, g) ) roles.add(role);
            }
            return roles;
        });
        return EnumSet.copyOf(r);
    }

    /**
     * Compute the roles of the requester on a device: union of its roles on each group of the device
     * @param access - access context
     * @param device - the device
     * @return the device roles, empty when no access
     */
    public EnumSet<DeviceRole> getDeviceRoles(UserDeviceAccess access, Device device) {
        if ( access.allAccess() ) return EnumSet.allOf(DeviceRole.class);
        EnumSet<DeviceRole> r = EnumSet.noneOf(DeviceRole.class);
        if ( device == null || device.getAssociatedGroups() == null ) return r;
        for ( DevGroupAssociated ga : device.getAssociatedGroups() ) {
            r.addAll(getRolesOnGroup(access, ga.getGroupId()));
            if ( r.size() == DeviceRole.values().length ) break;
        }
        return r;
    }

    /**
     * Compute the roles of the requester on a device, without access context (single device operations)
     * @param login - requester login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN, all the roles
     * @param device - the device
     * @return the device roles, empty when no access
     */
    public EnumSet<DeviceRole> getDeviceRoles(String login, boolean isGodAdmin, Device device) {
        return getDeviceRoles(new UserDeviceAccess(login, isGodAdmin), device);
    }

    /**
     * Verify a role on a group with the users module rights function (group hierarchy, ACLs and API keys)
     * @param login - requester login or apikey
     * @param role - expected role name, null to only verify the group belongs to the requester
     * @param orRole - alternative role name, can be null
     * @param groupId - group shortId
     * @return true when the requester has the role on the group
     */
    public boolean hasRoleOnGroup(String login, String role, String orRole, String groupId) {
        if ( groupId == null || groupId.isEmpty() ) return false;
        try {
            userCommon.getUserWithRolesAndGroups(login, role, orRole, groupId, true);
            return true;
        } catch (ITRightException | ITNotFoundException x) {
            return false;
        }
    }

    /**
     * True when the requester is group admin or local group admin on the group
     * @param login - requester login or apikey
     * @param isGodAdmin - requester has ROLE_GOD_ADMIN
     * @param groupId - group shortId
     * @return true when the group can be administrated
     */
    public boolean isGroupAdmin(String login, boolean isGodAdmin, String groupId) {
        if ( isGodAdmin ) return getGroup(groupId) != null;
        return hasRoleOnGroup(
                login,
                UsersRolesCache.StandardRoles.ROLE_GROUP_ADMIN.getRoleName(),
                UsersRolesCache.StandardRoles.ROLE_GROUP_LADMIN.getRoleName(),
                groupId
        );
    }

    /**
     * True when the group exists
     * @param groupId - group shortId
     * @return true when found
     */
    public boolean groupExists(String groupId) {
        return getGroup(groupId) != null;
    }

    /**
     * Get the name of a group
     * @param groupId - group shortId
     * @return the group name, null when not found
     */
    public String getGroupName(String groupId) {
        Group g = getGroup(groupId);
        return ( g != null ) ? g.getName() : null;
    }

    /**
     * True when the group belongs to the requester, directly or through a parent group, whatever the roles: decided by
     * the users module (no role required), memorized in the access context
     * @param access - access context
     * @param groupId - group shortId
     * @return true when the group can be displayed to the requester
     */
    public boolean isGroupVisible(UserDeviceAccess access, String groupId) {
        if ( groupId == null || groupId.isEmpty() ) return false;
        if ( access.allAccess() ) return true;
        return access.visibleByGroup.computeIfAbsent(groupId, g -> hasRoleOnGroup(access.login(), null, null, g));
    }

    /**
     * List the groups where the requester has at least one device role: the groups available to the requester
     * (users module, sub-groups included), each one verified by the users module rights function (in parallel,
     * answers memorized in the access context)
     * @param access - access context
     * @return group shortIds, empty for a god admin (no restriction) or when the groups can't be resolved
     */
    public Set<String> getAccessibleGroups(UserDeviceAccess access) {
        if ( access.allAccess() ) return new HashSet<>();
        HashSet<String> groups = new HashSet<>();
        try {
            List<GroupsHierarchySimplified> roots = userGroupRolesService.getAvailableGroups(access.login(), true, true, true);
            DeviceFamilyService.flattenGroups(roots, groups);
        } catch (ITParseException x) {
            log.warn("[devices] Unable to resolve the groups of {}, no device searchable : {}", access.login(), x.getMessage());
            return groups;
        }
        return groups.parallelStream()
                .filter(g -> !getRolesOnGroup(access, g).isEmpty())
                .collect(Collectors.toCollection(HashSet::new));
    }

    /**
     * Get a group and its sub-groups where the requester has a device role, each group verified by the users module
     * (a sub-group can be excluded by the users module rules, e.g. an ACL or a membership without the role)
     * @param access - access context
     * @param groupId - head group shortId
     * @param role - device role required on each group, null for any device role
     * @return the shortIds of the allowed groups
     */
    public Set<String> expandGroupWithRole(UserDeviceAccess access, String groupId, DeviceRole role) {
        return expandGroup(groupId).parallelStream()
                .filter(g -> {
                    EnumSet<DeviceRole> r = getRolesOnGroup(access, g);
                    return ( role == null ) ? !r.isEmpty() : r.contains(role);
                })
                .collect(Collectors.toCollection(HashSet::new));
    }

    /**
     * Get a group and its sub-groups
     * @param groupId - head group shortId
     * @return the shortIds, the head included; only the head when the hierarchy can't be loaded
     */
    public Set<String> expandGroup(String groupId) {
        HashSet<String> groups = new HashSet<>();
        groups.add(groupId);
        try {
            for ( Group g : groupsServices.getGroupsListByShortId(groupId).getList() ) {
                groups.add(g.getShortId());
            }
        } catch (ITNotFoundException x) {
            log.debug("[devices] Group {} hierarchy not found", groupId);
        }
        return groups;
    }

    /**
     * Get a group from the cache
     * @param groupId - group shortId
     * @return the group, null when not found
     */
    protected Group getGroup(String groupId) {
        if ( groupId == null ) return null;
        try {
            return groupsServices.getGroupByShortId(groupId);
        } catch (ITNotFoundException x) {
            return null;
        }
    }
}
