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

package com.disk91.contacts.mdb.entities;

import com.disk91.common.tools.CloneableObject;
import com.disk91.common.tools.CustomField;
import com.disk91.common.tools.EncryptionHelper;
import com.disk91.common.tools.HexCodingTools;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.contacts.mdb.entities.sub.PrivContactAlertPreference;
import com.disk91.groups.mdb.entities.Group;
import com.disk91.users.mdb.entities.sub.*;
import com.disk91.users.services.UsersRolesCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.ArrayList;

import static com.disk91.users.mdb.entities.sub.TwoFATypes.NONE;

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
    //   When this is empty, the contact is private to the owner.
    //   When a group is listed, the contact is visible to the group's user
    protected ArrayList<String> groups;

    // encryption salt
    protected byte[] salt;

    // language to be used for the user, 2x2 letters country code (fr-fr)
    protected String language;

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
    // Helper for CustomFields (Profile & Billing)
    // ================================================================================================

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
                if ( isEncryptedCustomField(name) ) {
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
                    if ( isEncryptedCustomField(name) ) {
                        cf.setValue(value);
                    } else {
                        cf.setValue(EncryptionHelper.encrypt(value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
                    }
                    return;
                }
            }
            // not found, add it
            CustomField cf = new CustomField();
            cf.setName(name);
            if ( isEncryptedCustomField(name) ) {
                cf.setValue(value);
            } else {
                cf.setValue(EncryptionHelper.encrypt(value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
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


    /**
     * Get the custom field value from the profile ; decrypt the value
     * @param name
     * @return
     * @throws ITNotFoundException
     * @throws ITParseException
     */
    public String getProfileCustomFieldByName(String name) throws ITNotFoundException, ITParseException {
        if ( this.profile == null || this.profile.getCustomFields() == null) throw new ITNotFoundException();
        for ( CustomField cf : this.profile.getCustomFields() ) {
            if ( cf.getName().compareTo(name) == 0 ) {
                if ( isEncryptedCustomField(name) ) {
                    return cf.getValue();
                } else {
                    return EncryptionHelper.decrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
                }
            }
        }
        throw new ITNotFoundException();
    }

    /**
     * Set the custom field value in the profile, encrypt the value. If the value is null, remove the field
     * @param name
     * @param value
     * @throws ITNotFoundException
     * @throws ITParseException
     */
    public void upsertProfileCustomFieldByName(String name, String value) throws ITParseException {
        if ( this.profile == null ) this.profile = new UserProfile();
        if ( this.profile.getCustomFields() == null ) this.profile.setCustomFields(new ArrayList<>());

        if ( value == null) {
            // remove the field
            CustomField toRem = null;
            for ( CustomField cf : this.profile.getCustomFields() ) {
                if ( cf.getName().compareTo(name) == 0 ) {
                    toRem = cf;
                    break;
                }
            }
            if ( toRem != null ) this.profile.getCustomFields().remove(toRem);
        } else {
            // search of it for upsert
            for (CustomField cf : this.profile.getCustomFields()) {
                if (cf.getName().compareTo(name) == 0) {
                    // found, update it or remove it
                    if ( isEncryptedCustomField(name) ) {
                        cf.setValue(value);
                    } else {
                        cf.setValue(EncryptionHelper.encrypt(value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
                    }
                    return;
                }
            }
            // not found, add it
            CustomField cf = new CustomField();
            cf.setName(name);
            if ( isEncryptedCustomField(name) ) {
                cf.setValue(value);
            } else {
                cf.setValue(EncryptionHelper.encrypt(value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            }
            this.profile.getCustomFields().add(cf);
        }
    }

    /**
     * Delete a custom field from the profile, if the field does not exist, do nothing
     * @param name
     * @throws ITParseException
     */
    public void deleteProfileCustomFieldByName(String name) throws ITParseException {
        upsertProfileCustomFieldByName(name, null);
    }

    // ================================================================================================
    // Encryption Management
    // ================================================================================================
    @Transient
    private static final String IV = "0123456789abcdef0123456789abcdef"; // 16 bytes IV for AES encryption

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
     * server key located in configuration file (file system), application key (jar file)
     * and the userSecret (database) derivative from the user clear text password.
     * All are 16 bytes long. the 3 keys are xored to compose the encryption key.
     * IV is static from that class
     * @return
     */
    protected byte[] getEncryptionKey() throws ITParseException {
        if ( userSecret == null || userSecret.length() < 32 ) throw new ITParseException("User secret not set - sz("+(userSecret==null?"0":userSecret.length())+")!");
        byte[] serverKey = HexCodingTools.getByteArrayFromHexString(this.serverKey);
        byte[] applicationKey = HexCodingTools.getByteArrayFromHexString(this.applicationKey);
        byte[] userKey = HexCodingTools.getByteArrayFromHexString(this.userSecret);
        if ( serverKey.length != 16 || applicationKey.length != 16 || userKey.length != 16 ) {
            log.error("[users] Encryption key is not 16 bytes long");
            throw new ITParseException("Encryption key are not 16 bytes long");
        }
        byte[] encryptionKey = new byte[16];
        for ( int i=0; i< encryptionKey.length; i++) {
            encryptionKey[i] = (byte) (serverKey[i] ^ applicationKey[i] ^ userKey[i]);
        }
        return encryptionKey;
    }

    /**
     * Verify a given password for this user
     * @param _password to be tested
     * @return true when the password matches
     */
    public boolean isRightPassword(String _password) {
        if ( _password == null || this.password == null ) return false;
        try {
            // Bcrypt path — already in the target format, no migration needed
            if (this.password.startsWith(HASH_PREFIX_BCRYPT)) {
                String bcryptHash = this.password.substring(HASH_PREFIX_BCRYPT.length());
                BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
                return encoder.matches(_password, bcryptHash);
            }

            // Legacy SHA-256 path (with or without the {sha256} prefix)
            String storedHash = this.password.startsWith(HASH_PREFIX_SHA256)
                    ? this.password.substring(HASH_PREFIX_SHA256.length())
                    : this.password;

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(this.salt);
            byte[] computed = digest.digest(_password.getBytes(StandardCharsets.UTF_8));
            boolean matches = HexCodingTools.bytesToHex(computed).equals(storedHash);

            if (matches) {
                // Migrate to bcrypt on the first successful login after the upgrade
                BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
                this.password = HASH_PREFIX_BCRYPT + encoder.encode(_password);
            }

            return matches;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Set the userSecret based on userPassword
     * @param password
     */
    protected byte[] generateUserSecret(String password) throws ITParseException {
        try {
            // Hash the password for the encryption key (purpose is to be able to lock personal data without having to
            // delete the user account and let the user to later reactivate its account by logging into the system
            char[] passwordChars = password.toCharArray();
            PBEKeySpec spec = new PBEKeySpec(passwordChars, this.salt, 65536, 128);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return skf.generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException e) {
            log.error("[users] Error while hashing password - generateUserSecret {}", e.getMessage());
            throw new ITParseException("Unsupported hashing algorithm");
        } catch (InvalidKeySpecException e) {
            log.error("[users] Error while hashing password - generateUserSecret {}", e.getMessage());
            throw new ITParseException("Invalid key spec");
        }
    }

    public void restoreUserSecret(String password) throws ITParseException {
        this.userSecret = HexCodingTools.bytesToHex(this.generateUserSecret(password));
    }

    /**
     * Clear the user secret, so the personal data can't be decrypted anymore (until next login)
     */
    public void clearUserSecret() {
        this.userSecret = null;
    }

    /**
     * Create a new Session Secret, this is invalidating all the JWT sessions
     */
    public void renewSessionSecret() {
        this.sessionSecret = HexCodingTools.getRandomHexString(64);
    }

    /**
     * Return true until the user has been expired and personal information can't be decrypted anymore
     */
    public boolean isPersonalDataAccessible() {
        return ( this.userSecret != null && !this.userSecret.isEmpty() );
    }


    /**
     * When the password is changed, it is necessary to rekey all information, as the password is used as a key
     * in the signature of user data. The password is also hashed with salt
     * @param clearEmail - because in some certain situation we need to reinit the email when encrypted...
     * @param password - clear text password
     * @param create - true if the password is created for the first time (no rekeying required)
     *
     * Return true in most of situation but false when the profile has been reset
     */
    public boolean changePassword(String clearEmail, String password, boolean create)
    throws ITParseException
    {
        // Make sure structure is complete
        if ( this.roles == null ) this.roles = new ArrayList<>();
        if ( this.acls == null ) this.acls = new ArrayList<>();
        if ( this.groups == null ) this.groups = new ArrayList<>();
        if ( this.profile == null ) this.profile = new UserProfile();
        if ( this.billingProfile == null ) this.billingProfile = new UserBillingProfile();
        if ( this.alertPreference == null ) this.alertPreference = new UserAlertPreference();

        // If creation we need to generate a new salt
        if ( create ) {
            this.salt = new byte[16];
            SecureRandom random = new SecureRandom();
            random.nextBytes(this.salt);
            this.renewSessionSecret();  // generate SessionSecret
            this.version = USER_VERSION;
        }

        try {

            byte[] passwordHashForEncryption = this.generateUserSecret(password);
            BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
            String bcryptPassword = HASH_PREFIX_BCRYPT + encoder.encode(password);

            if ( ! create && this.isPersonalDataAccessible() ) {
                // We need to rekey all the encrypted data
                // Decode all Data ...
                String _email = ( this.email != null ) ? this.getEncEmail() : null;
                String _getRegistrationIP = ( this.registrationIP != null ) ? this.getEncRegistrationIP() : null;
                ArrayList<CustomField> _getCustomFields = (this.getCustomFields() != null )?this.getEncCustomFields():null;
                String _getProfileGender = (this.profile.getGender() != null )? this.getEncProfileGender() : null;
                String _getProfileFirstName = (this.profile.getFirstName() != null )? this.getEncProfileFirstName() :null;
                String _getProfileLastName = (this.profile.getLastName() != null )?this.getEncProfileLastName() :null;
                String _getProfilePhone = (this.profile.getPhoneNumber() != null )?this.getEncProfilePhone():null;
                String _getProfileAddress = (this.profile.getAddress() != null )?this.getEncProfileAddress() : null;
                String _getProfileCity = (this.profile.getCity() != null )?this.getEncProfileCity():null;
                String _getProfileZipCode = (this.profile.getZipCode() != null )?this.getEncProfileZipCode():null;
                String _getProfileCountry = (this.profile.getCountry() != null )?this.getEncProfileCountry():null;
                String _getTimezone = (this.profile.getTimezone() != null)?this.getEncProfileTimezone():null;
                ArrayList<CustomField> _getProfileCustomFields = (this.profile.getCustomFields() != null )?this.getEncProfileCustomFields():null;
                String _getBillingGender = (this.billingProfile.getGender() != null )?this.getEncBillingGender():null;
                String _getBillingFirstName = (this.billingProfile.getFirstName() != null )?this.getEncBillingFirstName():null;
                String _getBillingLastName = (this.billingProfile.getLastName() != null )?this.getEncBillingLastName():null;
                String _getBillingPhone = (this.billingProfile.getPhoneNumber() != null )?this.getEncBillingPhone():null;
                String _getBillingAddress = (this.billingProfile.getAddress() != null )?this.getEncBillingAddress():null;
                String _getBillingCity = (this.billingProfile.getCity() != null )?this.getEncBillingCity():null;
                String _getBillingZipCode = (this.billingProfile.getZipCode() != null )?this.getEncBillingZipCode():null;
                String _getBillingCountry = (this.billingProfile.getCountry() != null )?this.getEncBillingCountry():null;
                ArrayList<CustomField> _getBillingCustomFields = (this.billingProfile.getCustomFields() != null )?this.getEncBillingCustomFields():null;
                String _getBillingCompanyName = (this.billingProfile.getCompanyName() != null )?this.getEncBillingCompanyName():null;
                String _getBillingCountryCode = (this.billingProfile.getCountryCode()!= null )?this.getEncBillingCountryCode():null;
                String _getBillingVatNumber = (this.billingProfile.getVatNumber() != null )?this.getEncBillingVatNumber():null;
                String _getTwoFASecret = (this.twoFASecret != null )?this.getEncTwoFASecret():null;
                String _getPushAddress = (this.pushAddress != null)?this.getEncPushAddress():null;

                // Re-encrypt all data
                this.password = bcryptPassword;
                this.userSecret = HexCodingTools.bytesToHex(passwordHashForEncryption);
                if ( _email != null) this.setEncEmail(_email);
                if ( _getRegistrationIP != null) this.setEncRegistrationIP(_getRegistrationIP);
                if ( _getCustomFields != null) this.setEncCustomFields(_getCustomFields);
                if ( _getProfileGender != null) this.setEncProfileGender(_getProfileGender);
                if ( _getProfileFirstName != null) this.setEncProfileFirstName(_getProfileFirstName);
                if ( _getProfileLastName != null) this.setEncProfileLastName(_getProfileLastName);
                if ( _getProfilePhone != null) this.setEncProfilePhone(_getProfilePhone);
                if ( _getProfileAddress != null) this.setEncProfileAddress(_getProfileAddress);
                if ( _getProfileCity != null) this.setEncProfileCity(_getProfileCity);
                if ( _getProfileZipCode != null) this.setEncProfileZipCode(_getProfileZipCode);
                if ( _getProfileCountry != null) this.setEncProfileCountry(_getProfileCountry);
                if ( _getTimezone != null) this.setEncProfileTimezone(_getTimezone);
                if ( _getProfileCustomFields != null) this.setEncProfileCustomFields(_getProfileCustomFields);
                if ( _getBillingGender != null) this.setEncBillingGender(_getBillingGender);
                if ( _getBillingFirstName != null) this.setEncBillingFirstName(_getBillingFirstName);
                if ( _getBillingLastName != null) this.setEncBillingLastName(_getBillingLastName);
                if ( _getBillingPhone != null) this.setEncBillingPhone(_getBillingPhone);
                if ( _getBillingAddress != null) this.setEncBillingAddress(_getBillingAddress);
                if ( _getBillingCity != null) this.setEncBillingCity(_getBillingCity);
                if ( _getBillingZipCode != null) this.setEncBillingZipCode(_getBillingZipCode);
                if ( _getBillingCountry != null) this.setEncBillingCountry(_getBillingCountry);
                if ( _getBillingCustomFields != null) this.setEncBillingCustomFields(_getBillingCustomFields);
                if ( _getBillingCompanyName != null) this.setEncBillingCompanyName(_getBillingCompanyName);
                if ( _getBillingCountryCode != null) this.setEncBillingCountryCode(_getBillingCountryCode);
                if ( _getBillingVatNumber != null) this.setEncBillingVatNumber(_getBillingVatNumber);
                if ( _getTwoFASecret != null) this.setEncTwoFASecret(_getTwoFASecret);
                if ( _getPushAddress != null) this.setEncPushAddress(_getPushAddress);

                return true;

            } else {
                boolean normalCreation = true;
                // Save the change
                this.password = bcryptPassword;
                this.userSecret = HexCodingTools.bytesToHex(passwordHashForEncryption);

                // clear data
                if ( email != null) {
                    if ( clearEmail == null) {
                        log.error("[users] User reset due to expiration, with unknown email !");
                        this.setEncEmail("noreply@foo.bar"); // make sure not empty - until the associated TODO are managed
                    } else this.setEncEmail(clearEmail);
                    normalCreation = false;
                }
                if ( this.getRegistrationIP() != null) this.setRegistrationIP(null);
                this.setCustomFields(new ArrayList<>());
                this.setPushAddress(null);

                if ( this.getProfile() != null ) {
                    if (this.getProfile().getGender() != null) this.getProfile().setGender(null);
                    if (this.getProfile().getFirstName() != null) this.getProfile().setFirstName(null);
                    if (this.getProfile().getLastName() != null) this.getProfile().setLastName(null);
                    if (this.getProfile().getPhoneNumber() != null) this.getProfile().setPhoneNumber(null);
                    if (this.getProfile().getAddress() != null) this.getProfile().setAddress(null);
                    if (this.getProfile().getCity() != null) this.getProfile().setCity(null);
                    if (this.getProfile().getZipCode() != null) this.getProfile().setZipCode(null);
                    if (this.getProfile().getCountry() != null) this.getProfile().setCountry(null);
                    if (this.getProfile().getTimezone() != null) this.getProfile().setTimezone(null);
                    if (this.getProfile().getCustomFields() != null) this.getProfile().setCustomFields(new ArrayList<>());
                }
                if ( this.getBillingProfile() != null ) {
                    if ( this.getBillingProfile().getGender() != null) this.getBillingProfile().setGender(null);
                    if ( this.getBillingProfile().getFirstName() != null) this.getBillingProfile().setFirstName(null);
                    if ( this.getBillingProfile().getLastName() != null) this.getBillingProfile().setLastName(null);
                    if ( this.getBillingProfile().getPhoneNumber() != null) this.getBillingProfile().setPhoneNumber(null);
                    if ( this.getBillingProfile().getAddress() != null) this.getBillingProfile().setAddress(null);
                    if ( this.getBillingProfile().getCity() != null) this.getBillingProfile().setCity(null);
                    if ( this.getBillingProfile().getZipCode() != null) this.getBillingProfile().setZipCode(null);
                    if ( this.getBillingProfile().getCountry() != null) this.getBillingProfile().setCountry(null);
                    if ( this.getBillingProfile().getCustomFields() != null) this.getBillingProfile().setCustomFields(new ArrayList<>());
                    if ( this.getBillingProfile().getCompanyName() != null) this.getBillingProfile().setCompanyName(null);
                    if ( this.getBillingProfile().getCountryCode() != null) this.getBillingProfile().setCountryCode(null);
                    if ( this.getBillingProfile().getVatNumber() != null) this.getBillingProfile().setVatNumber(null);
                }
                // We must reset the 2FA in this situation
                // @TODO - it could be better to encrypt w/o the user secret to continue to use the 2FA secret.
                if ( this.getTwoFASecret() != null) {
                    this.setTwoFAType(NONE);
                    this.setTwoFASecret(null);
                }

                return normalCreation;
            }
        } catch (ITParseException e) {
            log.error("[users] Error while hashing password - changePassword {}", e.getMessage());
            throw new ITParseException("Invalid key spec");
        }

    }

    // ===================================================
    // Encrypted Setters / Getters

    @Transient
    private static String LOGINSALT_STR = "8c7b5e6d3f2a1b4c9d0e7f3a6c5b2d1e";
    /**
     * Set the login of the user, this is the login used to authenticate the user
     * We use a Hash of the login to avoid storing the login in clear text.
     * Login use a global slat and is global function
     * @return
     */
    public static String encodeLogin(String login) throws ITParseException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(HexCodingTools.getByteArrayFromHexString(LOGINSALT_STR));
            byte[] loginHash = digest.digest(login.getBytes(StandardCharsets.UTF_8));
            return HexCodingTools.bytesToHex(loginHash);
        } catch (NoSuchAlgorithmException e) {
            throw new ITParseException("Unsupported hashing algorithm");
        }
    }

    /**
     * Encode the email for search purpose, we use the 3 first letters of the email and the 3 first letters of the domain
     * as key that will be hashed and substring for search purpose.
     * @param email
     * @return
     * @throws ITParseException
     */
    public static ArrayList<String> encodeSearch(String email) throws ITParseException {
        String[] parts = email.split("@");
        ArrayList<String> ret = new ArrayList<>();
        String localPart = parts[0].substring(0, Math.min(parts[0].length(), 3));
        ret.add(encodeLogin(localPart).substring(0,8));
        if ( parts.length >= 2 ) {
            String domainPart = parts[1].substring(0, Math.min(parts[1].length(), 3));
            ret.add(encodeLogin(domainPart).substring(0,8));
        }
        return ret;
    }

    public void setEncLogin(String email) throws ITParseException {
        try {
            this.login = encodeLogin(email);
        } catch (ITParseException e) {
            log.error("[users] Error while hashing login", e);
            throw new ITParseException("Unsupported hashing algorithm");
        }
    }

    /**
     * Set the userSearch of the user, this is used to search for a user based on its login (email)
     * We use a Hash of the 3 first letters of the email and a hash of 3 first letters of the domain
     * to avoid storing the login in clear text. The hash uses the same salt as login. We only keep the 8 first letters
     * of the 2 hashes.
     * @param login
     * @throws ITParseException
     */
    public void setEncLoginSearch(String login) throws ITParseException {
        try {
            String[] parts = login.split("@");
            if ( parts.length != 2 ) throw new ITParseException("user-login-is-not-an-email");
            String localPart = parts[0].substring(0, Math.min(parts[0].length(), 3));
            String domainPart = parts[1].substring(0, Math.min(parts[1].length(), 3));
            this.userSearch = new ArrayList<>();
            this.userSearch.add(encodeLogin(localPart).substring(0,8));
            this.userSearch.add(encodeLogin(domainPart).substring(0,8));
        } catch (ITParseException e) {
            throw new ITParseException("user-login-hashing-issue");
        }
    }

    // ==============================================
    // ApiKey special
    // ==============================================


    /**
     * Verify if the given id is a regular user or an API Key
     * requiring an indirection
     * @param _login
     * @return
     */
    public static boolean isApiKey(String _login) {
        return _login.startsWith("apikey_");
    }

    public UserApiKeys getApiKey(String _login) throws ITNotFoundException {
        for ( UserApiKeys k : this.apiKeys ) {
            if ( k.getId().compareTo(_login) == 0) return k;
        }
        throw new ITNotFoundException("user-apikey-not-found");
    }

    /**
     * Clear the API Session Secret, so the API can't be used anymore
     */
    public void clearApiSessionSecret() {
        if ( this.apiKeys != null ) {
            this.apiKeys.forEach(UserApiKeys::disable);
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
        this.email = EncryptionHelper.encrypt(_email, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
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
        this.pushAddress = EncryptionHelper.encrypt(_pushAddress, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    // --- Registration IP

    /**
     * Encrypt the registration IP from the clear text value
     */
    public String getEncRegistrationIP() throws ITParseException {
        return EncryptionHelper.decrypt(this.registrationIP, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    /**
     * Encrypt the registration IP from the clear text value
     * @param _registrationIP - clear text registration IP
     */
    public void setEncRegistrationIP(String _registrationIP)  throws ITParseException {
        this.registrationIP = EncryptionHelper.encrypt(_registrationIP, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    /**
     * Decrypt the 2FA secret information
     */
    public String getEncTwoFASecret() throws ITParseException {
        return EncryptionHelper.decrypt(this.twoFASecret, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    /**
     * Encrypt the 2FA secret information
     * @param _twoFASecret - clear text 2FA secret
     */
    public void setEncTwoFASecret(String _twoFASecret)  throws ITParseException {
        this.twoFASecret = EncryptionHelper.encrypt(_twoFASecret, IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    // ====================================================
    // Custom Fields

    public static boolean isEncryptedCustomField(String name) {
        return !( name.startsWith("clear_") || name.startsWith("cbasic_"));
    }

    public ArrayList<CustomField> getEncCustomFields() throws ITParseException {
        ArrayList<CustomField> customFields = new ArrayList<>();
        if ( this.customFields == null ) this.customFields = new ArrayList<>();
        for ( CustomField cf : this.getCustomFields() ) {
            CustomField _cf = new CustomField();
            _cf.setName(cf.getName());
            if ( isEncryptedCustomField(cf.getName()) ) {
                _cf.setValue(EncryptionHelper.decrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            } else {
                _cf.setValue(cf.getValue());
            }
            customFields.add(_cf);
        }
        return customFields;
    }

    /**
     * Get the custom field value from the root ; decrypt the value
     * @param name
     * @return
     * @throws ITNotFoundException
     * @throws ITParseException
     */
    public CustomField getEncCustomField(String name) throws ITParseException, ITNotFoundException {
        if ( this.customFields == null ) throw new ITNotFoundException("custom-field-nod-found");
        for ( CustomField cf : this.getCustomFields() ) {
            if ( cf.getName().equals(name) ) {
                if ( isEncryptedCustomField(cf.getName()) ) {
                    CustomField _cf = new CustomField();
                    _cf.setName(cf.getName());
                    _cf.setValue(EncryptionHelper.decrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
                    return _cf;
                } else return cf.clone();
            }
        }
        throw new ITNotFoundException("custom-field-nod-found");
    }

    /**
     * Set the custom field value in the root, encrypt the value. If the value is null, remove the field
     * @param _cf - CustomField to be upserted / deleted
     * @return somethingHasChanged - true when the custom field list has been modified
     * @throws ITParseException
     */
    public boolean upsertEncCustomField(CustomField _cf) throws ITParseException {
        boolean somethingHasChanged = false;
        if ( this.customFields == null ) this.customFields = new ArrayList<>();
        CustomField toRemove = null;
        boolean exists = false;
        for ( CustomField cf : this.getCustomFields() ) {
            if ( cf.getName().equals(_cf.getName()) ) {
                exists = true;
                if ( _cf.getValue() == null || _cf.getValue().isEmpty() ) {
                    // remove the field
                    toRemove = cf;
                } else {
                    // found, update it if the value has changed
                    if ( isEncryptedCustomField(cf.getName()) ) {
                        String encValue = EncryptionHelper.encrypt(_cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
                        if (encValue != null && !encValue.equals(cf.getValue())) {
                            cf.setValue(EncryptionHelper.encrypt(_cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
                            somethingHasChanged = true;
                        }
                    } else {
                        if ( _cf.getValue() == null || cf.getValue() == null || !_cf.getValue().equals(cf.getValue()) ) {
                            if ( cf.getValue() != null && _cf.getValue() != null ) {
                                cf.setValue(_cf.getValue());
                                somethingHasChanged = true;
                            }
                        }
                    }
                }
                break; // name is unique, so we can stop here
            }
        }
        if ( toRemove != null ) {
            this.customFields.remove(toRemove);
            somethingHasChanged = true;
        } else {
            if (!exists && _cf.getValue() != null && !_cf.getValue().isEmpty()) {
                CustomField cf = new CustomField();
                cf.setName(_cf.getName());
                cf.setValue(EncryptionHelper.encrypt(_cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
                this.customFields.add(cf);
                somethingHasChanged = true;
            }
        }
        return somethingHasChanged;
    }


    public void setEncCustomFields(ArrayList<CustomField> _value)  throws ITParseException {
        ArrayList<CustomField> customFields = new ArrayList<>();
        if ( this.customFields == null ) this.customFields = new ArrayList<>();
        for ( CustomField cf : _value ) {
            CustomField _cf = new CustomField();
            _cf.setName(cf.getName());
            if ( isEncryptedCustomField(cf.getName()) ) {
                _cf.setValue(EncryptionHelper.encrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            } else {
                _cf.setValue(cf.getValue());
            }
            customFields.add(_cf);
        }
        this.setCustomFields(customFields);
    }

    // --------------------
    // Profile
    public String getEncProfileGender() throws ITParseException {
        return EncryptionHelper.decrypt(this.profile.getGender(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfileFirstName() throws ITParseException {
        if ( this.profile.getFirstName() == null || this.profile.getFirstName().isEmpty() ) return "";
        return EncryptionHelper.decrypt(this.profile.getFirstName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfileLastName() throws ITParseException {
        if ( this.profile.getLastName() == null || this.profile.getLastName().isEmpty() ) return "";
        return EncryptionHelper.decrypt(this.profile.getLastName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfilePhone() throws ITParseException {
        return EncryptionHelper.decrypt(this.profile.getPhoneNumber(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfileAddress() throws ITParseException {
        return EncryptionHelper.decrypt(this.profile.getAddress(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfileCity() throws ITParseException {
        return EncryptionHelper.decrypt(this.profile.getCity(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfileZipCode() throws ITParseException {
        return EncryptionHelper.decrypt(this.profile.getZipCode(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfileCountry() throws ITParseException {
        return EncryptionHelper.decrypt(this.profile.getCountry(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncProfileTimezone() throws ITParseException {
        return EncryptionHelper.decrypt(this.profile.getTimezone(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }


    public ArrayList<CustomField> getEncProfileCustomFields() throws ITParseException {
        ArrayList<CustomField> customFields = new ArrayList<>();
        for ( CustomField cf : this.profile.getCustomFields() ) {
            CustomField _cf = new CustomField();
            _cf.setName(cf.getName());
            _cf.setValue(EncryptionHelper.decrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            customFields.add(_cf);
        }
        return customFields;
    }

    public void setEncProfileGender(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setGender(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileFirstName(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setFirstName(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileLastName(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setLastName(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfilePhone(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setPhoneNumber(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileAddress(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setAddress(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileCity(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setCity(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileZipCode(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setZipCode(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileCountry(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setCountry(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileTimezone(String _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        this.profile.setTimezone(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncProfileCustomFields(ArrayList<CustomField> _value)  throws ITParseException {
        if (this.profile == null) throw new ITParseException("Profile not set");
        ArrayList<CustomField> customFields = new ArrayList<>();
        for ( CustomField cf : _value ) {
            CustomField _cf = new CustomField();
            _cf.setName(cf.getName());
            _cf.setValue(EncryptionHelper.encrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            customFields.add(_cf);
        }
        this.profile.setCustomFields(customFields);
    }


    // --------------------
    // Billing Profile

    public String getEncBillingGender() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getGender(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingFirstName() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getFirstName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingLastName() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getLastName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingPhone() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getPhoneNumber(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingAddress() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getAddress(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingCity() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getCity(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingZipCode() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getZipCode(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingCountry() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getCountry(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public ArrayList<CustomField> getEncBillingCustomFields() throws ITParseException {
        ArrayList<CustomField> customFields = new ArrayList<>();
        for ( CustomField cf : this.billingProfile.getCustomFields() ) {
            CustomField _cf = new CustomField();
            _cf.setName(cf.getName());
            _cf.setValue(EncryptionHelper.decrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            customFields.add(_cf);
        }
        return customFields;
    }

    public String getEncBillingCompanyName() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getCompanyName(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingCountryCode() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getCountryCode(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    public String getEncBillingVatNumber() throws ITParseException {
        return EncryptionHelper.decrypt(this.billingProfile.getVatNumber(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey()));
    }

    // ----

    public void setEncBillingGender(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setGender(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingFirstName(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setFirstName(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingLastName(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setLastName(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingPhone(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setPhoneNumber(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingAddress(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setAddress(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingCity(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setCity(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingZipCode(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setZipCode(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingCountry(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setCountry(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingCustomFields(ArrayList<CustomField> _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        ArrayList<CustomField> customFields = new ArrayList<>();
        for ( CustomField cf : _value ) {
            CustomField _cf = new CustomField();
            _cf.setName(cf.getName());
            _cf.setValue(EncryptionHelper.encrypt(cf.getValue(), IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
            customFields.add(_cf);
        }
        this.billingProfile.setCustomFields(customFields);
    }

    public void setEncBillingCompanyName(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setCompanyName(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingCountryCode(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setCountryCode(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    public void setEncBillingVatNumber(String _value)  throws ITParseException {
        if (this.billingProfile == null) throw new ITParseException("Profile not set");
        this.billingProfile.setVatNumber(EncryptionHelper.encrypt(_value, IV, HexCodingTools.bytesToHex(this.getEncryptionKey())));
    }

    // ================================================================================================
    // Get Group List ( another way to get acls but adding the virtual groups )
    // and other group related functions
    // ================================================================================================

    /**
     * Returns the list of the groups the user have access, including the virtual group.
     *  nd the ACL when scanAcl is true
     * @param scanAcl - when true, the ACLs are also scanned for groups
     * @return
     */
    public ArrayList<String> getAllGroups(boolean scanGroups, boolean scanAcl, boolean addVirtual) {
        ArrayList<String> _groups = new ArrayList<>();
        if ( addVirtual ) _groups.add(Group.getVirutalGroup(this.getLogin()));
        if ( scanGroups && this.groups != null ) _groups.addAll(this.getGroups());
        if ( scanAcl ) {
            for (UserAcl acl : this.acls) {
                _groups.add(acl.getGroup());
            }
        }
        return _groups;
    }

    /**
     * Get user default group name, application does not focus on group management will prefer this method.
     * @return
     */
    public String getDefaultGroupId() {
        return Group.getVirutalGroup(this.getLogin());
    }


    /**
     * Search a group in ACLs and return the ACL structure for getting the associated rights
     * Raise Exception when not found
     * @param group
     * @return
     * @throws ITNotFoundException
     */
    public UserAcl searchAclGroup(String group) throws ITNotFoundException {
        if ( this.getAcls() != null) {
            for ( UserAcl acl : this.getAcls() ) {
                if ( acl.getGroup().compareTo(group) == 0 ) return acl;
            }
        }
        throw new ITNotFoundException("user-group-not-in-acl");
    }


    /**
     * Check if a given group has been attributed to the user
     * When scanAcl, the ACL is also scanned if not, only the
     * direct attachments.
     * special response for the user virtual group
     * @param group - shortID of the group to search
     */
    public boolean isInGroup(String group, boolean scanAcl, boolean addVirtual) {
        ArrayList<String> groups = this.getAllGroups(true,scanAcl,addVirtual);
        for ( String g : groups ) {
            if ( g.compareTo(group) == 0 ) return true;
        }
        return false;
    }


    // ===================================================
    // Roles Management

    /**
     * Check if a given role has been attributed to the user
     * @param role
     */
    public boolean isInRole(String role) {
        if ( this.roles == null ) return false;
        for ( String r : this.roles ) {
            if ( r.compareTo(role) == 0 ) return true;
        }
        return false;
    }

    public boolean isInRole(UsersRolesCache.StandardRoles role) {
        return isInRole(role.getRoleName());
    }

    /**
     * Add a role to the user, if not already present
     * @param role
     */
    public void addRole(UsersRolesCache.StandardRoles role) {
        if ( this.roles == null ) this.roles = new ArrayList<>();
        if ( ! this.isInRole(role) ) this.roles.add(role.getRoleName());
    }

    /** Same with String interface */
    public void addRole(String roleName) {
        if ( this.roles == null ) this.roles = new ArrayList<>();
        if ( ! this.isInRole(roleName) ) this.roles.add(roleName);
    }


    // ========== CLONEABLE INTERFACE ==========

    public PrivContact clone() {
        PrivContact u = new PrivContact();
        u.setId(this.id);
        u.setVersion(this.version);
        u.setLogin(this.login);
        u.setPassword(this.password);
        u.setEmail(this.email);
        u.setPushAddress(this.pushAddress);

        // Clone the salt element by element of the Array
        byte[] _salt = new byte[this.salt.length];
        for (int i=0; i<this.salt.length; i++) {
            _salt[i] = this.salt[i];
        }
        u.setSalt(_salt);
        u.setSessionSecret(this.sessionSecret);
        u.setUserSecret(this.userSecret);
        u.setLastLogin(this.lastLogin);
        u.setCountLogin(this.countLogin);
        u.setRegistrationDate(this.registrationDate);
        u.setDeletionDate(this.deletionDate);
        u.setRegistrationIP(this.registrationIP);
        u.setModificationDate(this.modificationDate);
        u.setPasswordResetId(this.passwordResetId);
        u.setPasswordResetExp(this.passwordResetExp);
        u.setActive(this.active);
        u.setLocked(this.locked);
        u.setExpiredPassword(this.expiredPassword);
        u.setApiAccount(this.apiAccount);
        u.setApiAccountOwner(this.apiAccountOwner);
        u.setLanguage(this.language);
        u.setConditionValidation(this.conditionValidation);
        u.setConditionValidationDate(this.conditionValidationDate);
        u.setConditionValidationVer(this.conditionValidationVer);
        u.setLastComMessageSeen(this.lastComMessageSeen);
        u.setTwoFAType(this.twoFAType);
        u.setTwoFASecret(this.twoFASecret);

        // Create a copy of the roles list
        ArrayList<String> _roles = new ArrayList<String>(this.roles);
        u.setRoles(_roles);

        // Create a copy of the acls list
        ArrayList<UserAcl> _acls = new ArrayList<UserAcl>();
        for (UserAcl acl : this.acls) {
            _acls.add(acl.clone());
        }
        u.setAcls(_acls);

        // Create a copy of the groups list
        ArrayList<String> _groups = new ArrayList<String>();
        if ( this.groups != null ) {
            _groups.addAll(this.groups);
        }
        u.setGroups(_groups);

        // Create a copy the search keys
        ArrayList<String> _userSearch = new ArrayList<String>();
        if ( this.userSearch != null ) {
            _userSearch.addAll(this.userSearch);
        }
        u.setUserSearch(_userSearch);

        // Create & copy Custom Fields
        if (this.customFields != null) {
            ArrayList<CustomField> cf = new ArrayList<>();
            for (CustomField c : this.customFields) {
                cf.add(c.clone());
            }
            u.setCustomFields(cf);
        }

        // Create & copy Api Keys
        if (this.apiKeys != null) {
            ArrayList<UserApiKeys> cf = new ArrayList<>();
            for (UserApiKeys c : this.apiKeys) {
                cf.add(c.clone());
            }
            u.setApiKeys(cf);
        }

        u.setAlertPreference(this.alertPreference.clone());
        u.setProfile(this.profile.clone());
        u.setBillingProfile(this.billingProfile.clone());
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
