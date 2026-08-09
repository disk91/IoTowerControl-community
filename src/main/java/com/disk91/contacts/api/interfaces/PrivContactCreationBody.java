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
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * PrivContactCreationBody - Request body used to create a new contact.
 *
 * At least one of firstName or lastName is required.
 * At least one contact mean (email, phoneNumber, pushAddress) must be provided.
 * Groups can only be set by users with ROLE_CONTACT_ADMIN; others get their virtual group automatically.
 */
@Tag(name = "Contact creation body", description = "Request body to create a new contact")
public class PrivContactCreationBody {

    @Schema(
            description = "Contact first name",
            example = "John",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String firstName;

    @Schema(
            description = "Contact last name",
            example = "Doe",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String lastName;

    @Schema(
            description = "Contact email address",
            example = "john.doe@example.com",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String email;

    @Schema(
            description = "Contact phone number in E.164 format",
            example = "+33612345678",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String phoneNumber;

    @Schema(
            description = "Contact push notification address (device token or endpoint)",
            example = "fcm://device-token-xyz",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String pushAddress;

    @Schema(
            description = "Contact gender (free text, front-end decides the format)",
            example = "male",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String gender;

    @Schema(
            description = "Contact language preference, 2x2 letters ISO country code",
            example = "fr",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String language;

    @Schema(
            description = "Contact timezone, IANA timezone name",
            example = "CET",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String timeZone;

    @Schema(
            description = "Company name of the contact",
            example = "Acme Corp",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String companyName;

    @Schema(
            description = "Street address of the contact",
            example = "12 Rue de la Paix",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String address;

    @Schema(
            description = "City of the contact",
            example = "Paris",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String city;

    @Schema(
            description = "Zip or postal code of the contact",
            example = "75001",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String zipCode;

    @Schema(
            description = "ISO 3166-1 alpha-2 country code",
            example = "FR",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String countryCode;

    @Schema(
            description = "VAT number of the contact",
            example = "FR12345678901",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String vatNumber;

    @Schema(
            description = "List of group shortIds the contact should belong to. Only usable by ROLE_CONTACT_ADMIN. " +
                    "The requester virtual group is always added automatically.",
            example = "[\"grp-abc123\", \"grp-def456\"]",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected List<String> groups = new ArrayList<>();

    @Schema(
            description = "Optional custom fields attached to the contact",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected List<CustomField> customFields = new ArrayList<>();


    // ==========================
    // Getters & Setters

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

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getPushAddress() {
        return pushAddress;
    }

    public void setPushAddress(String pushAddress) {
        this.pushAddress = pushAddress;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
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

    public List<String> getGroups() {
        return groups;
    }

    public void setGroups(List<String> groups) {
        this.groups = groups;
    }

    public List<CustomField> getCustomFields() {
        return customFields;
    }

    public void setCustomFields(List<CustomField> customFields) {
        this.customFields = customFields;
    }
}
