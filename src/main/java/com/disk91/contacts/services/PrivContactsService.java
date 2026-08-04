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
import com.disk91.common.tools.exceptions.ITOverQuotaException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.contacts.api.interfaces.*;
import com.disk91.contacts.config.PrivActionCatalog;
import com.disk91.contacts.mdb.entities.PrivContact;
import com.disk91.contacts.mdb.repositories.PrivContactRepository;
import com.disk91.files.config.ActionCatalog;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.groups.services.GroupsServices;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UsersRolesCache;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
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
     * The support manager is allowed to modify an existing ticket created by any user. A trace of modifications is kept.
     * in the audit system (but modification are not traced).
     * There are quick modification concerning topic & content and full that can touch all the fields.
     *
     * The role ROLE_SUPPORT_MANAGER is required to call this function and verified upstream.
     *
     * @param requester
     * @param body
     * @param request
     * @throws ITParseException
     * @throws ITRightException
     */
    public void updateContact(
            String requester,
            PrivContactUpdateBody body,
            HttpServletRequest request
    ) throws ITParseException, ITRightException, ITNotFoundException {


    }


    // =====================================================================================================
    // Find Contacts
    // =====================================================================================================


    /**
     * List the contacts owned by the requester.
     *
     * @param requester
     * @param closedAsWell
     * @param request
     * @return
     */
    public List<PrivContactAbstractResponseItf> listContacts(
            String requester,
            HttpServletRequest request
    ) throws ITParseException, ITRightException {

        return response;
    }



    // =====================================================================================================
    // Hard delete contact
    // =====================================================================================================

    public void deleteContact(String contacId) throws ITNotFoundException {
    }




}
