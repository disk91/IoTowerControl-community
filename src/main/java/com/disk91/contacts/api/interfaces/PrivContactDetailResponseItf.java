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
package com.disk91.contacts.api.interfaces;

import com.disk91.common.tools.CustomField;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.contacts.mdb.entities.PrivContact;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * PrivContactDetailResponseItf - Full contact detail returned by the GET /{contactId} endpoint.
 *
 * All personal data fields are decrypted before being set. Keys must be set on the PrivContact
 * before calling the factory method, and cleaned afterward.
 */
@Tag(name = "Contact detail", description = "Full contact information returned by the detail endpoint")
public class PrivContactDetailResponseItf {

    @Schema(description = "Unique identifier of the contact", example = "64a1f3c2e4b0d9f3a2b1c0d7", requiredMode = Schema.RequiredMode.REQUIRED)
    protected String contactId;

    @Schema(description = "Contact first name", example = "John", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String firstName;

    @Schema(description = "Contact last name", example = "Doe", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String lastName;

    @Schema(description = "Contact email address", example = "john.doe@example.com", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String email;

    @Schema(description = "Contact phone number in E.164 format", example = "+33612345678", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String phoneNumber;

    @Schema(description = "Contact push notification address", example = "fcm://device-token-xyz", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String pushAddress;

    @Schema(description = "Contact gender (free text)", example = "male", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String gender;

    @Schema(description = "Language preference (2x2 ISO code)", example = "fr-fr", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String language;

    @Schema(description = "Timezone, IANA timezone name", example = "CET", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String timeZone;

    @Schema(description = "Company name", example = "Acme Corp", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String companyName;

    @Schema(description = "Street address", example = "12 Rue de la Paix", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String address;

    @Schema(description = "City", example = "Paris", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String city;

    @Schema(description = "Zip or postal code", example = "75001", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String zipCode;

    @Schema(description = "ISO 3166-1 alpha-2 country code", example = "FR", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String countryCode;

    @Schema(description = "VAT number", example = "FR12345678901", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected String vatNumber;

    @Schema(description = "List of group shortIds the contact belongs to", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected List<String> groups;

    @Schema(description = "Custom key/value fields attached to the contact (decrypted)", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected List<CustomField> customFields;

    @Schema(description = "Contact creation date in ms since epoch", example = "1700000000000", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected long creationDate;

    @Schema(description = "Contact last modification date in ms since epoch", example = "1700000000000", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    protected long modificationDate;

    @Schema(description = "True when the authenticated user owns this contact and holds ROLE_CONTACT_ADMIN or ROLE_CONTACT_WRITE", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    protected boolean editable;


    // ==========================
    // Factory

    /**
     * Build a full detail response from a PrivContact with keys already set for decryption.
     * Keys must be set before calling this method and cleaned afterward.
     * @param contact - contact with encryption keys set
     * @param editable - true when the requester owns this contact and holds a write/admin role
     * @return fully populated response with all fields decrypted
     */
    public static PrivContactDetailResponseItf of(PrivContact contact, boolean editable) {
        PrivContactDetailResponseItf r = new PrivContactDetailResponseItf();
        r.setContactId(contact.getId());
        r.setGroups(contact.getGroups() != null ? new ArrayList<>(contact.getGroups()) : new ArrayList<>());
        r.setCreationDate(contact.getCreationDate());
        r.setModificationDate(contact.getModificationDate());
        r.setEditable(editable);
        r.setLanguage(contact.getLanguage() != null ? contact.getLanguage() : "");
        r.setTimeZone(contact.getTimeZone() != null ? contact.getTimeZone() : "");

        // Decrypt personal identity fields
        try { r.setFirstName(contact.getEncFirstName()); } catch (ITParseException ignored) { r.setFirstName(""); }
        try { r.setLastName(contact.getEncLastName()); } catch (ITParseException ignored) { r.setLastName(""); }
        try { r.setEmail(contact.getEncEmail()); } catch (ITParseException ignored) { r.setEmail(""); }
        try { r.setPhoneNumber(contact.getEncPhoneNumber()); } catch (ITParseException ignored) { r.setPhoneNumber(""); }
        try { r.setPushAddress(contact.getEncPushAddress()); } catch (ITParseException ignored) { r.setPushAddress(""); }
        try { r.setGender(contact.getEncGender()); } catch (ITParseException ignored) { r.setGender(""); }

        // Decrypt address and billing fields
        try { r.setCompanyName(contact.getEncCompanyName()); } catch (ITParseException ignored) { r.setCompanyName(""); }
        try { r.setAddress(contact.getEncAddress()); } catch (ITParseException ignored) { r.setAddress(""); }
        try { r.setCity(contact.getEncCity()); } catch (ITParseException ignored) { r.setCity(""); }
        try { r.setZipCode(contact.getEncZipCode()); } catch (ITParseException ignored) { r.setZipCode(""); }
        try { r.setCountryCode(contact.getEncCountryCode()); } catch (ITParseException ignored) { r.setCountryCode(""); }
        try { r.setVatNumber(contact.getEncVatNumber()); } catch (ITParseException ignored) { r.setVatNumber(""); }

        // Decrypt all custom fields individually
        ArrayList<CustomField> decryptedFields = new ArrayList<>();
        if ( contact.getCustomFields() != null ) {
            for ( CustomField cf : contact.getCustomFields() ) {
                try {
                    String value = contact.getCustomFieldByName(cf.getName());
                    CustomField dec = new CustomField();
                    dec.setName(cf.getName());
                    dec.setValue(value);
                    decryptedFields.add(dec);
                } catch (Exception ignored) { }
            }
        }
        r.setCustomFields(decryptedFields);

        return r;
    }


    // ==========================
    // Getters & Setters

    public String getContactId() { return contactId; }
    public void setContactId(String contactId) { this.contactId = contactId; }

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }

    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }

    public String getPushAddress() { return pushAddress; }
    public void setPushAddress(String pushAddress) { this.pushAddress = pushAddress; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }

    public String getTimeZone() { return timeZone; }
    public void setTimeZone(String timeZone) { this.timeZone = timeZone; }

    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getZipCode() { return zipCode; }
    public void setZipCode(String zipCode) { this.zipCode = zipCode; }

    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }

    public String getVatNumber() { return vatNumber; }
    public void setVatNumber(String vatNumber) { this.vatNumber = vatNumber; }

    public List<String> getGroups() { return groups; }
    public void setGroups(List<String> groups) { this.groups = groups; }

    public List<CustomField> getCustomFields() { return customFields; }
    public void setCustomFields(List<CustomField> customFields) { this.customFields = customFields; }

    public long getCreationDate() { return creationDate; }
    public void setCreationDate(long creationDate) { this.creationDate = creationDate; }

    public long getModificationDate() { return modificationDate; }
    public void setModificationDate(long modificationDate) { this.modificationDate = modificationDate; }

    public boolean isEditable() { return editable; }
    public void setEditable(boolean editable) { this.editable = editable; }
}
