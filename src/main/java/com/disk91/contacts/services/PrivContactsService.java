/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
 *
 *    This software component is proprietary and may not be used without prior agreement
 *    and obtaining a license provided by its author. This software must not be
 *    redistributed in source code form that could be converted to a free/open-source license.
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
package com.disk91.contacts.services;

import com.disk91.audit.integration.AuditIntegration;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.common.tools.*;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.contacts.api.interfaces.*;
import com.disk91.contacts.config.PrivActionCatalog;
import com.disk91.contacts.mdb.entities.PrivContact;
import com.disk91.contacts.mdb.repositories.PrivContactRepository;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.groups.services.GroupsServices;
import com.disk91.groups.tools.GroupsList;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UsersRolesCache;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

@Service
public class PrivContactsService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // =====================================================================================================
    // Construction & Wiring
    // =====================================================================================================
    protected final UserCommon userCommon;
    protected final CommonConfig commonConfig;
    protected final EmailTools emailTools;
    protected final AuditIntegration auditIntegration;
    protected final PrivContactRepository privContactRepository;
    protected final GroupsServices groupsServices;

    public PrivContactsService(
            UserCommon _userCommon,
            CommonConfig _commonConfig,
            EmailTools _emailTools,
            AuditIntegration _auditIntegration,
            PrivContactRepository _privContactRepository,
            GroupsServices _groupsServices
    ) {
        this.userCommon = _userCommon;
        this.commonConfig = _commonConfig;
        this.emailTools = _emailTools;
        this.auditIntegration = _auditIntegration;
        this.privContactRepository  = _privContactRepository;
        this.groupsServices = _groupsServices;
    }


    // =====================================================================================================
    // FRONT-END API / Contact Creation
    // =====================================================================================================

    /**
     * Create a new contact
     *
     * Validates input, checks group access rights for admins, encrypts all personal data,
     * and persists the contact in database.
     *
     * @param requester - login or apikey of the requester
     * @param body - request body with contact information
     * @param req - http request for tracing (IP...)
     * @return the created and persisted PrivContact
     * @throws ITParseException - when required fields are missing or invalid
     * @throws ITRightException - when the requester tries to assign unauthorized groups
     * @throws ITNotFoundException - when the requester user cannot be found
     */
    public PrivContact createContact(
            String requester,
            PrivContactCreationBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        // Validate body presence
        if ( body == null ) {
            log.warn("[contacts] Contact creation called with null body by {}", requester);
            throw new ITParseException("contacts-creation-body-empty");
        }

        // At least one name (firstName or lastName) is required
        boolean hasFirstName = body.getFirstName() != null && !body.getFirstName().isBlank();
        boolean hasLastName  = body.getLastName()  != null && !body.getLastName().isBlank();
        if ( !hasFirstName && !hasLastName ) {
            log.debug("[contacts] Contact creation rejected: no name provided by {}", requester);
            throw new ITParseException("contacts-creation-name-required");
        }

        // At least one contact mean (email, phone, push) is required
        boolean hasEmail = body.getEmail() != null && !body.getEmail().isBlank();
        boolean hasPhone = body.getPhoneNumber() != null && !body.getPhoneNumber().isBlank();
        boolean hasPush  = body.getPushAddress() != null && !body.getPushAddress().isBlank();
        if ( !hasEmail && !hasPhone && !hasPush ) {
            log.debug("[contacts] Contact creation rejected: no contact mean provided by {}", requester);
            throw new ITParseException("contacts-creation-contact-mean-required");
        }

        // Validate email syntax when provided
        if ( hasEmail && !Tools.isValidEmailSyntax(body.getEmail()) ) {
            log.debug("[contacts] Contact creation rejected: invalid email format by {}", requester);
            throw new ITParseException("contacts-creation-email-invalid");
        }

        // Load requester to check roles and group membership
        User requestorUser = null;
        boolean isContactAdmin = false;
        try {
            requestorUser = userCommon.getUser(requester);
            isContactAdmin = requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN);
        } catch (ITNotFoundException e) {
            throw new ITRightException("contacts-creation-requester-not-found");
        }

        // Check rights
        if ( !requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_WRITE) && !isContactAdmin )
            throw new ITRightException("contacts-creation-no-rights");

        // Build the groups list the contact will belong to
        ArrayList<String> contactGroups = new ArrayList<>();

        // Admin can assign specific groups — verify requester has access to each requested group
        if ( isContactAdmin && body.getGroups() != null && !body.getGroups().isEmpty() ) {
            for ( String groupId : body.getGroups() ) {
                try {
                    userCommon.getUserWithRolesAndGroups(
                            requestorUser.getLogin(),
                            UsersRolesCache.StandardRoles.ROLE_CONTACT_WRITE.getRoleName(),
                            UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN.getRoleName(),
                            groupId,
                            false
                    );
                } catch (ITNotFoundException | ITRightException e) {
                    throw new ITRightException("contacts-creation-group-not-allowed");
                }
                contactGroups.add(groupId);
            }
        } else if ( !isContactAdmin && body.getGroups() != null && !body.getGroups().isEmpty() ) {
            // Non-admin user tried to assign groups — this is a hacking attempt
            log.warn("[contacts] Non-admin requester {} tried to assign groups to a new contact", requester);
            throw new ITRightException("contacts-creation-group-not-allowed");
        }

        // Build the contact entity with encrypted personal data
        PrivContact contact = PrivContact.of(
                requestorUser.getLogin(),
                body.getEmail(),
                body.getPhoneNumber(),
                body.getPushAddress(),
                body.getFirstName(),
                body.getLastName(),
                commonConfig.getEncryptionKey(),
                commonConfig.getApplicationKey()
        );
        contact.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
        contact.getGroups().addAll(contactGroups);

        if ( body.getGender() != null && !body.getGender().isBlank() ) {
            contact.setEncGender(body.getGender());
        }
        if ( body.getCompanyName() != null && !body.getCompanyName().isBlank() ) {
            contact.setEncCompanyName(body.getCompanyName());
        }
        if ( body.getAddress() != null && !body.getAddress().isBlank() ) {
            contact.setEncAddress(body.getAddress());
        }
        if ( body.getCity() != null && !body.getCity().isBlank() ) {
            contact.setEncCity(body.getCity());
        }
        if ( body.getZipCode() != null && !body.getZipCode().isBlank() ) {
            contact.setEncZipCode(body.getZipCode());
        }
        if ( body.getCountryCode() != null && !body.getCountryCode().isBlank() ) {
            contact.setEncCountryCode(body.getCountryCode());
        }
        if ( body.getVatNumber() != null && !body.getVatNumber().isBlank() ) {
            contact.setEncVatNumber(body.getVatNumber());
        }
        if ( body.getLanguage() != null && !body.getLanguage().isBlank() ) {
            contact.setLanguage(body.getLanguage());
        }
        if ( body.getTimeZone() != null && !body.getTimeZone().isBlank() ) {
            contact.setTimeZone(body.getTimeZone());
        }

        // Attach valid custom fields
        if ( body.getCustomFields() != null ) {
            for ( CustomField cf : body.getCustomFields() ) {
                if ( cf.getName() != null && !cf.getName().isBlank()
                  && cf.getValue() != null && !cf.getValue().isBlank()
                  && cf.getName().length() <= 256 ) {
                    contact.upsertCustomFieldByName(cf.getName(), cf.getValue());
                }
            }
        }
        contact.cleanKeys();

        // Persist and return
        PrivContact saved = privContactRepository.save(contact);
        log.debug("[contacts] Contact {} created by {}", saved.getId(), requester);

        // Audit log
        auditIntegration.auditLog(
                ModuleCatalog.Modules.CONTACTS,
                PrivActionCatalog.getActionName(PrivActionCatalog.Actions.CONTACTS_CREATION),
                requestorUser.getLogin(), "Contact creation: id={0} email_hash={1} phone_hash={2}",
                new String[]{saved.getId(), saved.getEmailHash(), saved.getPhoneHash()});

        return saved;
    }


    /**
     * Update an existing contact. Only the owner can modify a contact.
     * ROLE_CONTACT_ADMIN owners can also update the group list.
     * All body fields are optional: null means no change, empty string clears the field.
     * When groups is provided by an admin, it fully replaces the current list
     * (the owner virtual group is always preserved).
     *
     * @param requester - login or apikey of the requester
     * @param contactId - identifier of the contact to update
     * @param body - fields to update (null fields are ignored)
     * @param req - http request for tracing
     * @throws ITParseException - when a field value is invalid
     * @throws ITRightException - when requester is not the contact owner or tries unauthorized group changes
     * @throws ITNotFoundException - when the contact or requester is not found
     */
    public void updateContact(
            String requester,
            String contactId,
            PrivContactUpdateBody body,
            HttpServletRequest req
    ) throws ITParseException, ITRightException, ITNotFoundException {

        if ( body == null ) {
            log.warn("[contacts] Contact update called with null body by {}", requester);
            throw new ITParseException("contacts-update-body-empty");
        }

        // Load the contact
        PrivContact contact = privContactRepository.findById(contactId)
                .orElseThrow(() -> new ITNotFoundException("contacts-update-contact-not-found"));

        // Load requester to verify ownership and roles
        User requestorUser = null;
        try {
            requestorUser = userCommon.getUser(requester);
        } catch (ITNotFoundException e) {
            throw new ITRightException("contacts-update-requester-not-found");
        }

        // Only the owner can update a contact
        if ( !contact.getOwnerLogin().equals(requestorUser.getLogin()) ) {
            log.warn("[contacts] Requester {} tried to update contact {} owned by {}", requester, contactId, contact.getOwnerLogin());
            throw new ITRightException("contacts-update-not-owner");
        }

        boolean isContactAdmin = requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN);

        contact.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());

        // Apply non-null field updates
        if ( body.getFirstName() != null ) contact.setEncFirstName(body.getFirstName().trim());
        if ( body.getLastName()  != null ) contact.setEncLastName(body.getLastName().trim());

        if ( body.getEmail() != null ) {
            if ( !body.getEmail().isBlank() && !Tools.isValidEmailSyntax(body.getEmail()) ) {
                throw new ITParseException("contacts-update-email-invalid");
            }
            contact.setEncEmail(body.getEmail().trim());
        }
        if ( body.getPhoneNumber() != null ) contact.setEncPhoneNumber(body.getPhoneNumber().trim());
        if ( body.getPushAddress() != null ) contact.setEncPushAddress(body.getPushAddress().trim());
        if ( body.getGender()      != null ) contact.setEncGender(body.getGender());
        if ( body.getLanguage()    != null ) contact.setLanguage(body.getLanguage());
        if ( body.getTimeZone()    != null ) contact.setTimeZone(body.getTimeZone());
        if ( body.getCompanyName() != null ) contact.setEncCompanyName(body.getCompanyName());
        if ( body.getAddress()     != null ) contact.setEncAddress(body.getAddress());
        if ( body.getCity()        != null ) contact.setEncCity(body.getCity());
        if ( body.getZipCode()     != null ) contact.setEncZipCode(body.getZipCode());
        if ( body.getCountryCode() != null ) contact.setEncCountryCode(body.getCountryCode());
        if ( body.getVatNumber()   != null ) contact.setEncVatNumber(body.getVatNumber());

        // Update alert preferences to match current contact means state
        String currentEmail = contact.getEncEmail();
        String currentPhone = contact.getEncPhoneNumber();
        String currentPush  = contact.getEncPushAddress();
        contact.getAlertPreference().setEmailAlert(currentEmail != null && !currentEmail.isBlank());
        contact.getAlertPreference().setSmsAlert(currentPhone != null && !currentPhone.isBlank());
        contact.getAlertPreference().setPushAlert(currentPush != null && !currentPush.isBlank());

        // Group update: admin only, fully replaces current list (virtual group always preserved)
        if ( body.getGroups() != null ) {
            if ( !isContactAdmin ) {
                log.warn("[contacts] Non-admin requester {} tried to change groups on contact {}", requester, contactId);
                throw new ITRightException("contacts-update-group-not-allowed");
            }
            ArrayList<String> updatedGroups = new ArrayList<>();
            // Always keep the owner virtual group
            String virtualGroup = Group.getVirutalGroup(requestorUser.getLogin());
            updatedGroups.add(virtualGroup);
            for ( String groupId : body.getGroups() ) {
                try {
                    userCommon.getUserWithRolesAndGroups(
                            requestorUser.getLogin(),
                            UsersRolesCache.StandardRoles.ROLE_CONTACT_WRITE.getRoleName(),
                            UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN.getRoleName(),
                            groupId,
                            false
                    );
                } catch (ITNotFoundException | ITRightException e) {
                    log.warn("[contacts] Requester {} tried to assign unauthorized group {} on contact {}", requester, groupId, contactId);
                    throw new ITRightException("contacts-update-group-not-allowed");
                }
                if ( !updatedGroups.contains(groupId) ) updatedGroups.add(groupId);
            }
            contact.setGroups(updatedGroups);
        }

        // Apply custom field upserts / deletions
        if ( body.getCustomFields() != null ) {
            for ( CustomField cf : body.getCustomFields() ) {
                if ( cf.getName() != null && !cf.getName().isBlank() && cf.getName().length() <= 256 ) {
                    // null value removes the field, non-null upserts it
                    contact.upsertCustomFieldByName(cf.getName(), cf.getValue());
                }
            }
        }

        contact.setModificationDate(Now.NowUtcMs());
        contact.cleanKeys();

        privContactRepository.save(contact);
        log.debug("[contacts] Contact {} updated by {}", contactId, requester);

        auditIntegration.auditLog(
                ModuleCatalog.Modules.CONTACTS,
                PrivActionCatalog.getActionName(PrivActionCatalog.Actions.CONTACTS_UPDATE),
                requestorUser.getLogin(), "Contact update: id={0}",
                new String[]{contactId});
    }


    // =====================================================================================================
    // Find Contacts
    // =====================================================================================================


    /**
     * List contacts visible to the requester (through their groups and sub-groups), paginated,
     * sorted by modification date descending. Personal data is decrypted for the response.
     * Each contact carries an "editable" flag: true when the requester is the owner
     * and holds ROLE_CONTACT_ADMIN or ROLE_CONTACT_WRITE.
     *
     * @param requester - login or apikey of the requester
     * @param page - 0-based page index (clamped to >= 0)
     * @param size - page size (clamped to [1, 100])
     * @param req - http request for tracing
     * @return paginated response wrapping contact summaries
     * @throws ITNotFoundException - when no contacts are visible for this user
     * @throws ITRightException - when requester cannot be resolved
     */
    public PrivContactListResponseItf listContacts(
            String requester,
            int page,
            int size,
            HttpServletRequest req
    ) throws ITNotFoundException, ITRightException {

        // Clamp pagination parameters to safe bounds
        if ( page < 0 ) page = 0;
        if ( size <= 0 ) size = 25;
        if ( size > 100 ) size = 100;

        User requestorUser = null;
        try {
            requestorUser = userCommon.getUser(requester);
        } catch (ITNotFoundException e) {
            throw new ITRightException("contacts-list-requester-not-found");
        }

        // Build the complete set of group shortIds the requester can see:
        // direct groups (including virtual) + all their sub-groups
        HashSet<String> allGroups = new HashSet<>();
        for ( String groupId : requestorUser.getAllGroups(true, true, false) ) {
            allGroups.add(groupId);
            try {
                GroupsList gl = groupsServices.getGroupsListByShortId(groupId);
                for ( Group g : gl.getList() ) {
                    allGroups.add(g.getShortId());
                }
            } catch (ITNotFoundException ignored) { }
        }
        HashSet<String> visibleGroups = new HashSet<>();
        for ( String groupId : allGroups ) {
            try {
                userCommon.getUserWithRolesAndGroups(
                        requestorUser.getLogin(),
                        UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN.getRoleName(),
                        UsersRolesCache.StandardRoles.ROLE_CONTACT_USER.getRoleName(),
                        groupId,
                        false
                );
                visibleGroups.add(groupId);
            } catch (ITNotFoundException | ITRightException ignored) { }
        }
        visibleGroups.add(requestorUser.getDefaultGroupId());

        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "modificationDate"));
        Page<PrivContact> contactPage = privContactRepository.findByGroupsMembership(new ArrayList<>(visibleGroups), pageable);

        if ( contactPage.isEmpty() ) throw new ITNotFoundException("contacts-list-none-found");

        // Determine edit eligibility once for the whole page
        boolean canWrite = requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN)
                        || requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_WRITE);
        String ownerLogin = requestorUser.getLogin();

        // Decrypt and map each contact; compute editable flag per contact
        List<PrivContactAbstractResponseItf> items = new ArrayList<>();
        for ( PrivContact c : contactPage.getContent() ) {
            boolean editable = canWrite && c.getOwnerLogin().equals(ownerLogin);
            c.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
            items.add(PrivContactAbstractResponseItf.of(c, editable));
            c.cleanKeys();
        }

        PrivContactListResponseItf response = new PrivContactListResponseItf();
        response.setTotal(contactPage.getTotalElements());
        response.setPage(page);
        response.setSize(size);
        response.setContacts(items);

        return response;
    }


    // =====================================================================================================
    // Get full contact detail
    // =====================================================================================================

    /**
     * Get the full details of a contact by id.
     * The contact must belong to at least one group visible to the requester.
     * Personal data is fully decrypted.
     *
     * @param requester - login of the requester
     * @param contactId - identifier of the contact to fetch
     * @param req - http request for tracing
     * @return full decrypted contact detail
     * @throws ITNotFoundException - when the contact does not exist or is not visible to the requester
     * @throws ITRightException - when the requester account cannot be resolved
     */
    public PrivContactDetailResponseItf getContact(
            String requester,
            String contactId,
            HttpServletRequest req
    ) throws ITNotFoundException, ITRightException {

        // Load the contact, fail fast when not found
        PrivContact contact = privContactRepository.findById(contactId)
                .orElseThrow(() -> new ITNotFoundException("contacts-get-contact-not-found"));

        // Resolve requester
        User requestorUser = null;
        try {
            requestorUser = userCommon.getUser(requester);
        } catch (ITNotFoundException e) {
            throw new ITRightException("contacts-get-requester-not-found");
        }

        // Build the set of groups the requester can see (direct + sub-groups, with role check)
        HashSet<String> allGroups = new HashSet<>();
        for ( String groupId : requestorUser.getAllGroups(true, true, false) ) {
            allGroups.add(groupId);
            try {
                GroupsList gl = groupsServices.getGroupsListByShortId(groupId);
                for ( Group g : gl.getList() ) {
                    allGroups.add(g.getShortId());
                }
            } catch (ITNotFoundException ignored) { }
        }
        HashSet<String> visibleGroups = new HashSet<>();
        for ( String groupId : allGroups ) {
            try {
                userCommon.getUserWithRolesAndGroups(
                        requestorUser.getLogin(),
                        UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN.getRoleName(),
                        UsersRolesCache.StandardRoles.ROLE_CONTACT_USER.getRoleName(),
                        groupId,
                        false
                );
                visibleGroups.add(groupId);
            } catch (ITNotFoundException | ITRightException ignored) { }
        }
        visibleGroups.add(requestorUser.getDefaultGroupId());

        // Verify the contact is in at least one of the requester's visible groups
        boolean visible = contact.getGroups().stream().anyMatch(visibleGroups::contains);
        if ( !visible ) {
            log.warn("[contacts] Requester {} tried to access contact {} not visible to them", requester, contactId);
            throw new ITNotFoundException("contacts-get-contact-not-found");
        }

        // editable when owner + write or admin role
        boolean canWrite = requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN)
                        || requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_WRITE);
        boolean editable = canWrite && contact.getOwnerLogin().equals(requestorUser.getLogin());

        // Decrypt all fields and build response
        contact.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
        PrivContactDetailResponseItf response = PrivContactDetailResponseItf.of(contact, editable);
        contact.cleanKeys();

        return response;
    }

    // =====================================================================================================
    // Hard delete contact
    // =====================================================================================================

    /**
     * Hard-delete a contact. Only the owner or a ROLE_CONTACT_ADMIN can delete a contact.
     *
     * @param requester - login or apikey of the requester
     * @param contactId - identifier of the contact to delete
     * @param req - http request for tracing
     * @throws ITNotFoundException - when the contact is not found
     * @throws ITRightException - when requester has no right to delete
     */
    public void deleteContact(
            String requester,
            String contactId,
            HttpServletRequest req
    ) throws ITNotFoundException, ITRightException {

        PrivContact contact = privContactRepository.findById(contactId)
                .orElseThrow(() -> new ITNotFoundException("contacts-delete-contact-not-found"));

        User requestorUser = null;
        try {
            requestorUser = userCommon.getUser(requester);
        } catch (ITNotFoundException e) {
            throw new ITRightException("contacts-delete-requester-not-found");
        }

        boolean isOwner = contact.getOwnerLogin().equals(requestorUser.getLogin());
        boolean isAdmin = requestorUser.isInRole(UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN);

        if ( !isOwner && !isAdmin ) {
            log.warn("[contacts] Requester {} tried to delete contact {} owned by {}", requester, contactId, contact.getOwnerLogin());
            throw new ITRightException("contacts-delete-not-owner");
        }

        // Admin path: remove only the groups the admin has ROLE_CONTACT_ADMIN rights on.
        // If the contact ends up with only its owner's virtual group, hard-delete it.
        // Otherwise just save the reduced group list — the contact remains visible to other groups.
        if ( !isOwner ) {
            String ownerVirtualGroup = Group.getVirutalGroup(contact.getOwnerLogin());
            ArrayList<String> remainingGroups = new ArrayList<>();
            int initGroupSz = contact.getGroups().size();

            for ( String groupId : contact.getGroups() ) {
                // The owner's virtual group is never managed by the admin
                if ( groupId.equals(ownerVirtualGroup) ) {
                    remainingGroups.add(groupId);
                    continue;
                }
                // Check if requester has ROLE_CONTACT_ADMIN on this group
                boolean hasAdminRight = false;
                try {
                    userCommon.getUserWithRolesAndGroups(
                            requestorUser.getLogin(),
                            UsersRolesCache.StandardRoles.ROLE_CONTACT_ADMIN.getRoleName(),
                            null,
                            groupId,
                            false
                    );
                    hasAdminRight = true;
                } catch (ITNotFoundException | ITRightException ignored) { }

                if ( !hasAdminRight ) {
                    // Keep groups the admin cannot touch
                    remainingGroups.add(groupId);
                }
            }

            if ( remainingGroups.size() == 1 && remainingGroups.contains(ownerVirtualGroup) ) {
                // Contact is no longer visible to any group other than the owner — hard-delete
                privContactRepository.deleteById(contactId);
                log.info("[contacts] Contact {} fully deleted by admin {}", contactId, requester);
                auditIntegration.auditLog(
                        ModuleCatalog.Modules.CONTACTS,
                        PrivActionCatalog.getActionName(PrivActionCatalog.Actions.CONTACTS_ADMIN_FULL_DELETION),
                        requestorUser.getLogin(), "Contact full admin deletion: id={0} owner={1}",
                        new String[]{contactId,contact.getOwnerLogin()});

            } else if ( remainingGroups.size() == contact.getGroups().size() ) {
                // Admin had no rights on any of the contact's groups
                log.warn("[contacts] Admin {} has no rights on any group of contact {}", requester, contactId);
                throw new ITRightException("contacts-delete-no-group-rights");
            } else {
                // Partial removal: update the contact with the remaining groups
                contact.setGroups(remainingGroups);
                privContactRepository.save(contact);
                log.info("[contacts] Contact {} groups reduced by admin {}, remaining: {}", contactId, requester, remainingGroups);
                auditIntegration.auditLog(
                        ModuleCatalog.Modules.CONTACTS,
                        PrivActionCatalog.getActionName(PrivActionCatalog.Actions.CONTACTS_ADMIN_PARTIAL_DELETION),
                        requestorUser.getLogin(), "Contact partial admin deletion: id={0} owner={1} removed_grp={2}, remain_grp={3}",
                        new String[]{contactId,contact.getOwnerLogin(), ""+initGroupSz, ""+contact.getGroups().size()});
            }
        } else {
            // Owner always performs a full hard-delete
            privContactRepository.deleteById(contactId);
            log.info("[contacts] Contact {} deleted by owner {}", contactId, requester);
            auditIntegration.auditLog(
                    ModuleCatalog.Modules.CONTACTS,
                    PrivActionCatalog.getActionName(PrivActionCatalog.Actions.CONTACTS_OWNER_DELETION),
                    requestorUser.getLogin(), "Contact deletion: id={0}",
                    new String[]{contactId});

        }

    }



    // =====================================================================================================
    // Internal API
    // =====================================================================================================

    public PrivContact getOneContact(String id) throws ITNotFoundException {
        return privContactRepository.findById(id).orElseThrow(() -> new ITNotFoundException("contacts-contact-not-found"));
    }

    public List<PrivContact> getContactsByGroup(String groupId) {
        return privContactRepository.findByGroupsMembership(new ArrayList<>(List.of(groupId)));
    }

    public List<PrivContact> getContactsByOwnerAndPhoneHash(String ownerLogin, String phoneHash) {
        return privContactRepository.findByOwnerLoginAndPhoneHash(ownerLogin, phoneHash);
    }

    public List<PrivContact> getContactsByOwner(String ownerLogin) {
        return privContactRepository.findPrivContactsByOwnerLogin(ownerLogin);
    }

    public List<PrivContact> getContactsByCutomFieldNameAndValue(String customFieldName, String customFieldValue) {
        return privContactRepository.findPrivContactsByCustomFieldNameAndValue(customFieldName, customFieldValue);
    }


    public PrivContact save(PrivContact contact) {
        return privContactRepository.save(contact);
    }

    public void delete(PrivContact contact) {
        privContactRepository.delete(contact);
    }

}
