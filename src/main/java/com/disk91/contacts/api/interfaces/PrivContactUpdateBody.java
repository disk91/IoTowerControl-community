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

import java.util.List;

/**
 * PrivContactUpdateBody - Request body used to update an existing contact.
 *
 * All fields are optional. A null field means "leave unchanged".
 * An empty string clears the field. Groups, when provided by an admin, fully
 * replace the existing group list (the owner virtual group is always preserved).
 */
@Tag(name = "Contact update body", description = "Request body to update an existing contact")
public class PrivContactUpdateBody {

    @Schema(
            description = "First name of the contact. Null = no change, empty = clear.",
            example = "John",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String firstName;

    @Schema(
            description = "Last name of the contact. Null = no change, empty = clear.",
            example = "Doe",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String lastName;

    @Schema(
            description = "Email address of the contact. Null = no change, empty = clear.",
            example = "john.doe@example.com",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String email;

    @Schema(
            description = "Phone number in E.164 format. Null = no change, empty = clear.",
            example = "+33612345678",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String phoneNumber;

    @Schema(
            description = "Push notification address. Null = no change, empty = clear.",
            example = "fcm://device-token-xyz",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String pushAddress;

    @Schema(
            description = "Gender (free text). Null = no change, empty = clear.",
            example = "male",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String gender;

    @Schema(
            description = "Language preference, 2x2 letters ISO country code. Null = no change, empty = clear.",
            example = "fr-fr",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String language;

    @Schema(
            description = "Timezone, IANA timezone name. Null = no change, empty = clear.",
            example = "CET",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String timeZone;

    @Schema(
            description = "Company name. Null = no change, empty = clear.",
            example = "Acme Corp",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String companyName;

    @Schema(
            description = "Street address. Null = no change, empty = clear.",
            example = "12 Rue de la Paix",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String address;

    @Schema(
            description = "City. Null = no change, empty = clear.",
            example = "Paris",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String city;

    @Schema(
            description = "Zip or postal code. Null = no change, empty = clear.",
            example = "75001",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String zipCode;

    @Schema(
            description = "ISO 3166-1 alpha-2 country code. Null = no change, empty = clear.",
            example = "FR",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String countryCode;

    @Schema(
            description = "VAT number. Null = no change, empty = clear.",
            example = "FR12345678901",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String vatNumber;

    @Schema(
            description = "Replacement group list. Only usable by ROLE_CONTACT_ADMIN. " +
                    "Null = no change. Provided list fully replaces existing groups " +
                    "(the owner virtual group is always preserved).",
            example = "[\"grp-abc123\"]",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected List<String> groups;

    @Schema(
            description = "Custom fields to upsert. A field with a null value is removed. " +
                    "Fields absent from this list are left unchanged.",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected List<CustomField> customFields;


    // ==========================
    // Getters & Setters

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
}