/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2024.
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
package com.disk91.groups.services;

import com.disk91.audit.integration.AuditIntegration;
import com.disk91.billing.services.CrossBillingWrapperService;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.common.tools.exceptions.ITTooManyException;
import com.disk91.devices.services.DeviceFamilyService;
import com.disk91.groups.api.interfaces.GroupCreationBody;
import com.disk91.groups.api.interfaces.GroupUpdateBody;
import com.disk91.groups.config.ActionCatalog;
import com.disk91.groups.config.GroupsConfig;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCache;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UserGroupRolesService;
import com.disk91.users.services.UsersRolesCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class GroupsChangeServices {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    /*
     * This service provides functions to create, modify, move & delete groups
     * with the necessary operation to check the requestor rights
     */

    @Autowired
    protected GroupsConfig groupsConfig;

    @Autowired
    protected GroupsServices groupsServices;

    @Autowired
    protected UserCache userCache;

    @Autowired
    protected UserCommon userCommon;

    @Autowired
    protected UserGroupRolesService userGroupRolesService;

    @Autowired
    protected AuditIntegration auditIntegration;

    @Autowired
    protected CrossBillingWrapperService crossBillingWrapperService;

    @Autowired
    protected DeviceFamilyService deviceFamilyService;

    // =====================================================================================================
    // COMMON VERIFICATIONS
    // =====================================================================================================

    /**
     * Verify the default device family requested for a group. An empty value means no default family.
     * When set, the requester must be able to use the family: public, shared with a group visible to the
     * requester or personal and owned by the requester.
     * @param userId - who request the change (login or apikey)
     * @param familyId - requested default family id, null or blank for none
     * @return the family id to store, empty string when none
     * @throws ITParseException - when the family id format is invalid
     * @throws ITNotFoundException - when the family does not exist
     * @throws ITRightException - when the requester can't use the family
     */
    protected String verifyDefaultFamily(
            String userId,
            String familyId
    ) throws ITParseException, ITNotFoundException, ITRightException {
        if ( familyId == null || familyId.isBlank() ) return "";
        String id = familyId.trim();
        try {
            deviceFamilyService.checkFamilyAssignable(userId, id);
        } catch (ITParseException x) {
            log.warn("[groups] Invalid default family id requested by {}", userId);
            throw new ITParseException("groups-default-family-invalid");
        } catch (ITNotFoundException x) {
            throw new ITNotFoundException("groups-default-family-unknown");
        } catch (ITRightException x) {
            log.warn("[groups] User {} requested default family {} without access", userId, id);
            throw new ITRightException("groups-default-family-refused");
        }
        return id;
    }

    // =====================================================================================================
    // CREATE GROUPS
    // =====================================================================================================

    /**
     * Create a subgroup, attached to any other group
     * The root group requires to be GROUP_LADMIN to be created , or GROUP_ADMIN
     * The group is attached to the user creating it.
     *
     * Group creation is creating audit log
     *
     * @param userId - who request creation
     * @param body - information to create the group
     * @throws ITNotFoundException - Requested parent group does not exist
     * @throws ITRightException - in case the user does not have the required role required or ACL on parent group
     * @throws ITParseException - wong body information, user not existing or depth too deep (should not happen here)
     */
    public void createSubGroup(
            String userId,
            GroupCreationBody body
    ) throws ITNotFoundException, ITRightException, ITParseException {

        // Make sure the group exists
        Group group = null;
        try {
            group = groupsServices.getGroupByShortId(body.getParentId());
        } catch (ITNotFoundException x) {
            throw new ITNotFoundException("groups-get-not-found");
        }

        User user = null;
        try {
             user = userCommon.getUserWithRolesAndGroups(
                    userId,
                    UsersRolesCache.StandardRoles.ROLE_GROUP_ADMIN.getRoleName(),
                    UsersRolesCache.StandardRoles.ROLE_GROUP_LADMIN.getRoleName(),
                    group.getShortId(),
                    groupsConfig.isGroupVituralAllowsSub()
            );
        } catch (ITNotFoundException x){
            log.error("[groups] Sub group creation for a not existing user");
            throw new ITParseException("groups-invalid-user-request");
        } catch (ITRightException x) {
            throw new ITRightException("groups-group-creation-refused");
        }

        // Check the rights for group creation (related to billing)
        if ( !crossBillingWrapperService.billingGroupCreationAuthorized(userId, body.getParentId()) ) {
            throw new ITRightException("groups-group-creation-refused-billing");
        }

        // The default family, when set, must be usable by the requester
        String defaultFamily = verifyDefaultFamily(userId, body.getDefaultFamily());

        // Here the user and the group rights are ok to proceed.
        Group newGroup = new Group();
        try {
            String shortId = groupsServices.getNewShortId();
            newGroup.init(body.getName(), body.getDescription(), shortId, user.getLanguage(),body.isAlertGroup());
            newGroup.setDefaultFamily(defaultFamily);
            newGroup.addUnderGroup(group, groupsConfig.getGroupsMaxDepth());
            newGroup.setCreationBy(user.getLogin());
            groupsServices.flushGroup(group.getShortId());
            groupsServices.saveGroup(newGroup);
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.GROUPS,
                    ActionCatalog.getActionName(ActionCatalog.Actions.CREATION),
                    user.getLogin(),
                    "User {0} created sub group {1} with shortId {2} under group {3}",
                    new String[]{user.getLogin(), newGroup.getName(), newGroup.getShortId(), body.getParentId()}
            );
        } catch (ITTooManyException x) {
            throw new ITParseException(x.getMessage());
        }

        // No need to change the user configuration as it is a subgroup, the user keep the upper layer
        // in his structure.

    }

    /**
     * Create a root group, not attached to any other group
     * The root group requires to be GROUP_ADMIN to be created
     * Later the group will be attached to a user. The group is
     * attached to the user creating it.
     *
     * Group creation is creating audit log
     *
     * @param userId - who request creation
     * @param body - information to create the group
     * @throws ITNotFoundException - should not happen, just in case the uer load at the beginning disappear before end
     * @throws ITRightException - in case the user does not have the ADMIn role required
     * @throws ITParseException - wong body information, user not existing or depth too deep (should not happen here)
     */
    public void createGroup(
            String userId,
            GroupCreationBody body
    ) throws ITNotFoundException, ITRightException, ITParseException {

        // Make sure no parent group provided
        if ( body.getParentId() != null && !body.getParentId().isEmpty() ) {
            throw new ITParseException("groups-creation-with-parentid-set");
        }

        // Make sure the user can create a group
        User user = null;
        try {
            user = userCommon.getUserWithRolesAndGroups(
                    userId,
                    UsersRolesCache.StandardRoles.ROLE_GROUP_ADMIN.getRoleName(),
                    null,
                    null,
                    false
            );
        } catch (ITNotFoundException x){
            log.error("[groups] Sub group creation for a not existing user");
            throw new ITParseException("groups-invalid-user-request");
        } catch (ITRightException x) {
            throw new ITRightException("groups-group-creation-refused");
        }

        // Check the rights for group creation (related to billing)
        if ( !crossBillingWrapperService.billingGroupCreationAuthorized(userId, body.getParentId()) ) {
            throw new ITRightException("groups-group-creation-refused-billing");
        }

        // The default family, when set, must be usable by the requester
        String defaultFamily = verifyDefaultFamily(userId, body.getDefaultFamily());

        // Here the user and the group rights are ok to proceed.
        Group newGroup = new Group();
        try {
            String shortId = groupsServices.getNewShortId();
            newGroup.init(body.getName(), body.getDescription(), shortId, user.getLanguage(), body.isAlertGroup());
            newGroup.setDefaultFamily(defaultFamily);
            newGroup.setCreationBy(user.getLogin());
            groupsServices.saveGroup(newGroup);
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.GROUPS,
                    ActionCatalog.getActionName(ActionCatalog.Actions.CREATION),
                    user.getLogin(),
                    "User {0} created group {1} with shortId {2}",
                    new String[]{user.getLogin(), newGroup.getName(), newGroup.getShortId()}
            );
        } catch (ITTooManyException x) {
            throw new ITParseException(x.getMessage());
        }

        // Need to add the group in the UserProfile
        userGroupRolesService.addGroup(user,newGroup);
    }


    // =====================================================================================================
    // UPDATE GROUPS
    // =====================================================================================================

    /**
     * Update a group: name, description, alert flag and default device family. Fields left null are not changed.
     * The requester must be GROUP_ADMIN or have GROUP_LADMIN on the group (or one of its parents).
     * The default device family is verified only when it changes, so a group keeping a family the requester
     * can't see anymore can still be updated; an empty value removes the default family.
     *
     * Group update is creating audit log
     *
     * @param userId - who request the update
     * @param shortId - group to update
     * @param body - fields to update
     * @throws ITNotFoundException - group or default family does not exist
     * @throws ITRightException - requester does not have the rights on the group or on the default family
     * @throws ITParseException - invalid body, virtual group or unknown user
     */
    public void updateGroup(
            String userId,
            String shortId,
            GroupUpdateBody body
    ) throws ITNotFoundException, ITRightException, ITParseException {

        if ( body == null || shortId == null || shortId.isBlank() ) throw new ITParseException("groups-update-invalid-request");
        // Virtual groups are built from the user profile, they can't be stored
        if ( Group.isVirtualGroup(shortId) ) throw new ITParseException("groups-update-virtual-group");

        Group group;
        try {
            group = groupsServices.getGroupByShortId(shortId);
        } catch (ITNotFoundException x) {
            throw new ITNotFoundException("groups-get-not-found");
        }
        if ( !group.isActive() ) throw new ITNotFoundException("groups-get-not-found");

        User user;
        try {
            user = userCommon.getUserWithRolesAndGroups(
                    userId,
                    UsersRolesCache.StandardRoles.ROLE_GROUP_ADMIN.getRoleName(),
                    UsersRolesCache.StandardRoles.ROLE_GROUP_LADMIN.getRoleName(),
                    group.getShortId(),
                    false
            );
        } catch (ITNotFoundException x){
            log.error("[groups] Group update for a not existing user");
            throw new ITParseException("groups-invalid-user-request");
        } catch (ITRightException x) {
            log.warn("[groups] User {} attempted to update group {} without rights", userId, shortId);
            throw new ITRightException("groups-group-update-refused");
        }

        // Apply the requested changes
        if ( body.getName() != null ) {
            if ( body.getName().isBlank() ) throw new ITParseException("groups-update-invalid-name");
            group.setName(body.getName().trim());
        }
        if ( body.getDescription() != null ) group.setDescription(body.getDescription());
        if ( body.getAlertGroup() != null ) group.setAlertGroup(body.getAlertGroup());
        if ( body.getDefaultFamily() != null ) {
            String requested = body.getDefaultFamily().trim();
            if ( requested.compareTo(group.getDefaultFamily()) != 0 ) {
                group.setDefaultFamily(verifyDefaultFamily(userId, requested));
            }
        }
        group.setModificationDateMs(Now.NowUtcMs());
        groupsServices.saveGroup(group);

        auditIntegration.auditLog(
                ModuleCatalog.Modules.GROUPS,
                ActionCatalog.getActionName(ActionCatalog.Actions.UPDATE),
                user.getLogin(),
                "User {0} updated group {1} with shortId {2}, default family {3}",
                new String[]{user.getLogin(), group.getName(), group.getShortId(), group.getDefaultFamily()}
        );
    }




}
