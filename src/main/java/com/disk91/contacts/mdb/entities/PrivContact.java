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

package com.disk91.contacts.mdb.entities;

import com.disk91.common.tools.*;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.contacts.mdb.entities.sub.PrivContactAlertPreference;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.users.mdb.entities.sub.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;

@Document(collection = "contacts_contacts")
@CompoundIndexes({
        @CompoundIndex(name = "contacts-contacts-owner", def = "{'ownerLogin': 'hashed'}"),
})
public class PrivContact implements CloneableObject<PrivContact> {

   @Transient
   private final Logger log = LoggerFactory.getLogger(this.getClass());

   @Transient
   private static final int CONTACT_VERSION = 1;
   @Transient
   private static final String CONTACT_PREFIX  = "contact_";

    @Id
    protected String id;

    // Document version, used for later structure evolution
    protected int version;

    // Hash or the email for encrypted search
    @Indexed(name = "idx_contact_email")
    @Field("emailHash")
    protected String emailHash;
    // Hash or the phone number for encrypted search
    @Indexed(name = "idx_contact_phone")
    @Field("phoneHash")
    protected String phoneHash;

    // Owner login
    protected String ownerLogin;

    // ======================================
    // Contact data

    // Base64 Encrypted email
    protected String email;
    // Base64 Encrypted push Address
    protected String pushAddress;
    // Base64 Encrypted phone number (e164)
    protected String phoneNumber;

    // List of groups having access to the contact (for public contact)
    //   When contact is private to the owner, group is user_loginHash
    //   When other group are listed, the contact is visible to the group's user
    protected ArrayList<String> groups;

    // encryption salt
    protected byte[] salt;

    // language to be used for the user, 2x2 letters country code (fr-fr)
    protected String language;

    // IANA timezone name (e.g. CET, Europe/Paris)
    protected String timeZone;

    // User Alerts preferences
    protected PrivContactAlertPreference alertPreference;

    // User gender (free text, front decides) encrypted
    private String gender;

    // User first name (encrypted)
    private String firstName;

    // User last name (encrypted)
    private String lastName;

    // Name of the company
    private String companyName;

    // address (encrypted)
    private String address;

    // city (encrypted)
    private String city;

    // zip code (encrypted)
    private String zipCode;

    // ISO 2 char country code
    private String countryCode;

    // VAT number
    private String vatNumber;

    // Custom fields, contains key / value pairs, encrypted
    private ArrayList<CustomField> customFields;

    // Last profile modification date in Ms since epoch
    protected long creationDate;

    // Last profile modification date in Ms since epoch
    protected long modificationDate;

    // ================================================================================================
    // Constructor
    // ================================================================================================

    public static PrivContact of(String _ownerLogin, String _email, String _phone, String _pushAddress, String _firstName, String _lastName, String serverKey, String appKey) throws ITParseException {
        PrivContact contact = new PrivContact();
        contact.setKeys(serverKey, appKey);
        long now = Now.NowUtcMs();

        contact.setCreationDate(now);
        contact.setModificationDate(now);
        contact.setVersion(CONTACT_VERSION);

        contact.setOwnerLogin(_ownerLogin);
        contact.setEncEmail(_email);
        contact.setEncPhoneNumber(_phone);
        contact.setEncPushAddress(_pushAddress);
        contact.setEncFirstName(_firstName);
        contact.setEncLastName(_lastName);

        contact.setGroups(new ArrayList<>());
        contact.getGroups().add(Group.getVirutalGroup(_ownerLogin));

        contact.setAlertPreference(new PrivContactAlertPreference());
        contact.getAlertPreference().setEmailAlert(_email != null && !_email.isEmpty());
        contact.getAlertPreference().setSmsAlert(_phone != null && !_phone.isEmpty());
        contact.getAlertPreference().setPushAlert(_pushAddress != null && !_pushAddress.isEmpty());

        contact.setEncGender("");
        contact.setEncCompanyName("");
        contact.setEncAddress("");
        contact.setEncCity("");
        contact.setEncZipCode("");
        contact.setEncCountryCode("");
        contact.setEncVatNumber("");
        contact.setLanguage("");
        contact.setTimeZone("");

        contact.setCustomFields(new ArrayList<>());

        contact.cleanKeys();
        return contact;
    }


    // ================================================================================================
    // Helper for CustomFields (Profile & Billing)
    // ================================================================================================

    // ====================================================
    // Custom Fields

    public static boolean isEncryptedCustomField(String name) {
        return !( name.startsWith("clear_") || name.startsWith("cbasic_") || name.startsWith("chide_") );
    }


    /**
     * Get the custom field value from root ; decrypt the value
     * @param name
     * @return
     * @throws ITNotFoundException
     * @throws ITParseException
     */
    public String getCustomFieldByName(String name) throws ITNotFoundException, ITParseException {
        if ( this.getCustomFields() == null) throw new ITNotFoundException();
        for ( CustomField cf : this.getCustomFields() ) {
            if ( cf.getName().compareTo(name) == 0 ) {
                if ( !isEncryptedCustomField(name) ) {
                    return cf.getValue();
                } else {
                    return EncryptionHelper.decrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
                }
            }
        }
        throw new ITNotFoundException();
    }

    /**
     * Set the custom field value in the root, encrypt the value. If the value is null, remove the field
     * @param name
     * @param value
     * @throws ITNotFoundException
     * @throws ITParseException
     */
    public void upsertCustomFieldByName(String name, String value) throws ITParseException {
        if ( this.getCustomFields() == null ) this.setCustomFields(new ArrayList<>());

        if ( value == null) {
            // remove the field
            CustomField toRem = null;
            for ( CustomField cf : this.getCustomFields() ) {
                if ( cf.getName().compareTo(name) == 0 ) {
                    toRem = cf;
                    break;
                }
            }
            if ( toRem != null ) this.getCustomFields().remove(toRem);
        } else {
            // search of it for upsert
            for (CustomField cf : this.getCustomFields()) {
                if (cf.getName().compareTo(name) == 0) {
                    // found, update it or remove it
                    if ( !isEncryptedCustomField(name) ) {
                        cf.setValue(value.trim());
                    } else {
                        cf.setValue(EncryptionHelper.encrypt(value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
                    }
                    return;
                }
            }
            // not found, add it
            CustomField cf = new CustomField();
            cf.setName(name);
            if ( !isEncryptedCustomField(name) ) {
                cf.setValue(value.trim());
            } else {
                cf.setValue(EncryptionHelper.encrypt(value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            }
            this.getCustomFields().add(cf);
        }
    }

    /**
     * Delete a custom field from root, if the field does not exist, do nothing
     * @param name
     * @throws ITParseException
     */
    public void deleteCustomFieldByName(String name) throws ITParseException {
        upsertCustomFieldByName(name, null);
    }


    // ================================================================================================
    // Encryption Management
    // ================================================================================================
    @Transient
    private static final String IV = "ee6f313f58b0ceecc1e53b9735fa492e"; // 16 bytes IV for AES encryption

    @Transient
    private String serverKey = null;

    @Transient
    private String applicationKey = null;

    public void setKeys(String serverKey, String applicationKey) {
        this.serverKey = serverKey;
        this.applicationKey = applicationKey;
    }

    public void cleanKeys() {
        this.serverKey = null;
        this.applicationKey = null;
    }

    /**
     * Generate the encryption key used for the personal or confidential data encryption
     * This key is based on different element to maximize the security. It required the
     * server key located in configuration file (file system) and application key (jar file) and salt hey (local)
     * All are 16 bytes long. The 2 keys are xored to compose the encryption key.
     * IV is static from that class
     * @return
     */
    protected byte[] getEncryptionKey() throws ITParseException {
        // First usage, init salt
        if ( this.salt == null || this.salt.length == 0 ) {
            this.salt = HexCodingTools.getByteArrayFromHexString(HexCodingTools.getRandomHexString(32));
        }
        if ( this.serverKey == null || this.applicationKey == null ) {
            throw new ITParseException("contacts-missing-encryption-keys");
        }
        byte[] serverKey = HexCodingTools.getByteArrayFromHexString(this.serverKey);
        byte[] applicationKey = HexCodingTools.getByteArrayFromHexString(this.applicationKey);
        if ( serverKey.length != 16 || applicationKey.length != 16 || this.salt.length != 16) {
            log.error("[users] Encryption key are not 16 bytes long");
            throw new ITParseException("Encryption key are not 16 bytes long");
        }
        byte[] encryptionKey = new byte[16];
        for ( int i=0; i< encryptionKey.length; i++) {
            encryptionKey[i] = (byte) (serverKey[i] ^ applicationKey[i] ^ this.salt[i]);
        }
        return encryptionKey;
    }


    // ===================================================
    // Encrypted Setters / Getters

    // Must use the same as User for searches
    @Transient
    private static String SALT_STR = "8c7b5e6d3f2a1b4c9d0e7f3a6c5b2d1e";
    /**
     * Set the login of the user, this is the login used to authenticate the user
     * We use a Hash of the login to avoid storing the login in clear text.
     * Login use a global salt and is global function
     * @return
     */
    public static String hashString(String str) throws ITParseException {
        if ( str == null || str.isBlank()) {return "";}
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(HexCodingTools.getByteArrayFromHexString(SALT_STR));
            byte[] strHash = digest.digest(str.getBytes(StandardCharsets.UTF_8));
            return HexCodingTools.bytesToHex(strHash);
        } catch (NoSuchAlgorithmException e) {
            throw new ITParseException("contact-unsupported-hashing-algorithm");
        }
    }


    // --- Email

    /**
     * Returns the clear text email
     * @return
     */
    public String getEncEmail() throws ITParseException {
        return EncryptionHelper.decrypt(this.email, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    /**
     * Encrypt the email from the clear text value
     * @param _email - clear text email
     */
    public void setEncEmail(String _email)  throws ITParseException {
        if ( _email == null ) _email = "";
        this.email = EncryptionHelper.encrypt(_email.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
        this.emailHash = hashString(_email);
    }

    // --- Push address

    /**
     * Decrypt the pushAddress
     * @return
     * @throws ITParseException
     */
    public String getEncPushAddress() throws ITParseException {
        return EncryptionHelper.decrypt(this.pushAddress, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    /**
     * Encrypt the pushAddress
     * @param _pushAddress
     * @throws ITParseException
     */
    public void setEncPushAddress(String _pushAddress)  throws ITParseException {
        if ( _pushAddress == null ) _pushAddress = "";
        this.pushAddress = EncryptionHelper.encrypt(_pushAddress.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    // --- phone number

    /**
     * Encrypt the registration IP from the clear text value
     */
    public String getEncPhoneNumber() throws ITParseException {
        return EncryptionHelper.decrypt(this.phoneNumber, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    /**
     * Encrypt the phone number from the clear text value
     * @param _phoneNumber - clear text phone number
     */
    public void setEncPhoneNumber(String _phoneNumber)  throws ITParseException {
        if ( _phoneNumber == null ) _phoneNumber = "";
        this.phoneNumber = EncryptionHelper.encrypt(_phoneNumber.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
        this.phoneHash = hashString(_phoneNumber.trim());
    }



    // --------------------
    // Profile
    public String getEncGender() throws ITParseException {
        return EncryptionHelper.decrypt(this.getGender(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncFirstName() throws ITParseException {
        if ( this.getFirstName() == null || this.getFirstName().isEmpty() ) return "";
        return EncryptionHelper.decrypt(this.getFirstName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncLastName() throws ITParseException {
        if ( this.getLastName() == null || this.getLastName().isEmpty() ) return "";
        return EncryptionHelper.decrypt(this.getLastName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncAddress() throws ITParseException {
        return EncryptionHelper.decrypt(this.getAddress(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncCity() throws ITParseException {
        return EncryptionHelper.decrypt(this.getCity(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncZipCode() throws ITParseException {
        return EncryptionHelper.decrypt(this.getZipCode(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncCountryCode() throws ITParseException {
        return EncryptionHelper.decrypt(this.getCountryCode(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }


    public void setEncGender(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setGender(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncFirstName(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setFirstName(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncLastName(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setLastName(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncAddress(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setAddress(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncCity(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setCity(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncZipCode(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setZipCode(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncCountryCode(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setCountryCode(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }



    // --------------------
    // Billing Profile


    public String getEncCompanyName() throws ITParseException {
        return EncryptionHelper.decrypt(this.getCompanyName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }


    public String getEncVatNumber() throws ITParseException {
        return EncryptionHelper.decrypt(this.getVatNumber(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    // ----


    public void setEncCompanyName(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setCompanyName(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncVatNumber(String _value)  throws ITParseException {
        if ( _value == null ) _value = "";
        this.setVatNumber(EncryptionHelper.encrypt(_value.trim(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    // ================================================================================================
    // Get Group List ( another way to get acls but adding the virtual groups )
    // and other group related functions
    // ================================================================================================


    /**
     * Get user default group name, application does not focus on group management will prefer this method.
     * @return
     */
    public String getDefaultGroupId() {
        return Group.getVirutalGroup(this.getOwnerLogin());
    }


    /**
     * Check if a given group has been attributed to the user
     * When scanAcl, the ACL is also scanned if not, only the
     * direct attachments.
     * special response for the user virtual group
     * @param group - shortID of the group to search
     */
    public boolean isInGroup(String group, boolean scanAcl, boolean addVirtual) {
        for ( String g : this.groups ) {
            if ( g.compareTo(group) == 0 ) return true;
        }
        return false;
    }



    // ========== CLONEABLE INTERFACE ==========

    public PrivContact clone() {
        PrivContact u = new PrivContact();
        u.setId(this.id);
        u.setVersion(this.version);
        u.setEmailHash(this.getEmailHash());
        u.setPhoneHash(this.getPhoneHash());
        u.setOwnerLogin(this.getOwnerLogin());
        u.setEmail(this.email);
        u.setPushAddress(this.pushAddress);
        u.setPhoneNumber(this.phoneNumber);

        // Create a copy of the groups list
        ArrayList<String> _groups = new ArrayList<String>();
        if ( this.groups != null ) {
            _groups.addAll(this.groups);
        }
        u.setGroups(_groups);

        // Clone the salt element by element of the Array
        byte[] _salt = new byte[this.salt.length];
        for (int i=0; i<this.salt.length; i++) {
            _salt[i] = this.salt[i];
        }
        u.setSalt(_salt);

        u.setLanguage(this.language);
        u.setTimeZone(this.timeZone);
        u.setAlertPreference(this.alertPreference.clone());
        u.setGender(this.gender);
        u.setFirstName(this.firstName);
        u.setLastName(this.lastName);
        u.setCompanyName(this.companyName);
        u.setAddress(this.address);
        u.setCity(this.city);
        u.setZipCode(this.zipCode);
        u.setCountryCode(this.countryCode);
        u.setVatNumber(this.vatNumber);

        // Create & copy Custom Fields
        if (this.customFields != null) {
            ArrayList<CustomField> cf = new ArrayList<>();
            for (CustomField c : this.customFields) {
                cf.add(c.clone());
            }
            u.setCustomFields(cf);
        }


        u.setCreationDate(this.creationDate);
        u.setModificationDate(this.modificationDate);

        return u;
    }


    // =============  GETTER / SETTER ==========


    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public String getEmailHash() {
        return emailHash;
    }

    public void setEmailHash(String emailHash) {
        this.emailHash = emailHash;
    }

    public String getPhoneHash() {
        return phoneHash;
    }

    public void setPhoneHash(String phoneHash) {
        this.phoneHash = phoneHash;
    }

    public String getOwnerLogin() {
        return ownerLogin;
    }

    public void setOwnerLogin(String ownerLogin) {
        this.ownerLogin = ownerLogin;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPushAddress() {
        return pushAddress;
    }

    public void setPushAddress(String pushAddress) {
        this.pushAddress = pushAddress;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public ArrayList<String> getGroups() {
        return groups;
    }

    public void setGroups(ArrayList<String> groups) {
        this.groups = groups;
    }

    public byte[] getSalt() {
        return salt;
    }

    public void setSalt(byte[] salt) {
        this.salt = salt;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public void setTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    public PrivContactAlertPreference getAlertPreference() {
        return alertPreference;
    }

    public void setAlertPreference(PrivContactAlertPreference alertPreference) {
        this.alertPreference = alertPreference;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = companyName;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getZipCode() {
        return zipCode;
    }

    public void setZipCode(String zipCode) {
        this.zipCode = zipCode;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public String getVatNumber() {
        return vatNumber;
    }

    public void setVatNumber(String vatNumber) {
        this.vatNumber = vatNumber;
    }

    public ArrayList<CustomField> getCustomFields() {
        return customFields;
    }

    public void setCustomFields(ArrayList<CustomField> customFields) {
        this.customFields = customFields;
    }

    public long getCreationDate() {
        return creationDate;
    }

    public void setCreationDate(long creationDate) {
        this.creationDate = creationDate;
    }

    public long getModificationDate() {
        return modificationDate;
    }

    public void setModificationDate(long modificationDate) {
        this.modificationDate = modificationDate;
    }

    public String getServerKey() {
        return serverKey;
    }

    public void setServerKey(String serverKey) {
        this.serverKey = serverKey;
    }

    public String getApplicationKey() {
        return applicationKey;
    }

    public void setApplicationKey(String applicationKey) {
        this.applicationKey = applicationKey;
    }
}
