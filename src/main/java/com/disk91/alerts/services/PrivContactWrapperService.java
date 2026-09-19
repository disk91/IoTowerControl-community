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
package com.disk91.alerts.services;

import com.disk91.alerts.interfaces.ContactTarget;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.services.PrivCaptchaService;
import com.disk91.common.tools.Tools;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.contacts.mdb.entities.PrivContact;
import com.disk91.contacts.services.PrivContactsService;
import com.disk91.users.config.UsersConfig;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class PrivContactWrapperService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivCaptchaService privCaptchaService;

    @Autowired
    protected UsersConfig usersConfig;

    @Autowired
    protected PrivContactsService  privContactsService;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected UserCommon userCommon;

    @PostConstruct
    private void initPrivContactWrapperService() {
        // Make sure the service is initialized
        log.info("[contacts] [nce] initPrivContactWrapperService");
    }

    @FunctionalInterface
    private interface SafeStringSupplier {
        String get() throws ITParseException;
    }

    private String safeString(SafeStringSupplier supplier) {
        try {
            return supplier.get();
        } catch (ITParseException x) {
            return "";
        }
    }


    /**
     * From a contact ID passed as a parameter, we retrieve the information needed to generate the alert and store it in a contact target record.
     * This function does not perform any permission checks. Permission validation must be handled upstream.
     * @param group
     * @return
     */
    public ContactTarget getTargetFromContact(String group) {
        if ( group.startsWith("ctc_") || group.startsWith("ctu_")) {
            String contactId = group.substring("ctc_".length());
            try {
                PrivContact contact = privContactsService.getOneContact(contactId);
                contact.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());

                // search for the associated user if exists
                User u = null;
                ContactTarget c = null;
                // search if the contact is a registered user email / phone number
                // This is only for the ctu type of users
                if ( group.startsWith("ctu_") ) {
                    try {
                        if (contact.getEmail() != null && !contact.getEmail().isEmpty()) {
                            u = userCommon.getUser(contact.getEmailHash());
                        }
                    } catch (ITNotFoundException ignored) {
                    }
                    try {
                        if (u == null && contact.getPhoneNumber() != null && !contact.getPhoneNumber().isEmpty()) {
                            List<User> users = userCommon.getUsersWithPhoneNumber(contact.getEncPhoneNumber());
                            if (users != null && users.size() == 1) {
                                u = users.getFirst();
                            }
                        }
                    } catch (ITParseException ignored) {
                    }
                }
                if ( u == null ) {
                    // no matching user
  try {
           log.info(Tools.inBlue("[contact][alert] no user found for " + group + " add contact with phone " + safeString(contact::getEncPhoneNumber) + " and hash " + User.encodeLogin(safeString(contact::getEncPhoneNumber)) + " to target list"));
      } catch (ITParseException e) {
      log.error(Tools.inRed("[contact][alert] error encoding phone number for logging: " + e.getMessage()));
 }
                    c = new ContactTarget(
                            group,
                            null,
                            contact.getLanguage(),
                            contact.getAlertPreference(),
                            true,
                            safeString(contact::getEncFirstName),
                            safeString(contact::getEncLastName),
                            safeString(contact::getEncGender),
                            contact.getTimeZone(),
                            safeString(contact::getEncEmail),
                            safeString(contact::getEncPhoneNumber),
                            safeString(contact::getEncPushAddress)
                    );
                } else {
                    // found a matching user
log.info(Tools.inBlue("[contact][alert] found user "+u.getLogin()+" for "+group+" add contact with phone "+safeString(contact::getEncPhoneNumber)+" to target list"));
                    u.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                    c = new ContactTarget(
                            u.getLogin(),
                            null,
                            u.getLanguage(),
                            u.getAlertPreference(),
                            true,
                            safeString(u::getEncProfileFirstName),
                            safeString(u::getEncProfileLastName),
                            safeString(u::getEncProfileGender),
                            safeString(u::getEncProfileTimezone),
                            safeString(u::getEncEmail),
                            safeString(u::getEncProfilePhone),
                            safeString(u::getEncPushAddress)
                    );
                    u.cleanKeys();
                }
                contact.cleanKeys();
                return c;
            } catch (ITNotFoundException x) {
                return null;
            }
        }
        return null;
    }

    /**
     * Starting from a user group and its group identifier, we retrieve all contacts that reference that group.
     * These contacts can then be returned as a list of target contacts, ready to be consumed by the alerting system.
     * @param group - group ID
     * @return
     */
    public List<ContactTarget> getTargetsFromGroup(String group) {
        List<PrivContact> contacts = privContactsService.getContactsByGroup(group);
        ArrayList<ContactTarget> targets = new ArrayList<>();
        if ( contacts != null) {
            for (PrivContact contact : contacts) {
                contact.setKeys(commonConfig.getEncryptionKey(), commonConfig.getApplicationKey());
                targets.add(new ContactTarget(
                        "ctc_" + contact.getId(),
                        null,
                        contact.getLanguage(),
                        contact.getAlertPreference(),
                        true,
                        safeString(contact::getEncFirstName),
                        safeString(contact::getEncLastName),
                        safeString(contact::getEncGender),
                        contact.getTimeZone(),
                        safeString(contact::getEncEmail),
                        safeString(contact::getEncPhoneNumber),
                        safeString(contact::getEncPushAddress)
                ));
                contact.cleanKeys();
            }
        }
        return targets;
    }

}
