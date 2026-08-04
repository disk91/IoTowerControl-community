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

import com.disk91.contacts.mdb.entities.PrivContact;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * PrivContactCreationResponseItf - Response returned on successful contact creation.
 *
 * Fields:
 * - contactId: the MongoDB document identifier of the newly created contact
 */
@Tag(name = "Contact creation response", description = "Response returned on success when a contact is created")
public class PrivContactCreationResponseItf {

    @Schema(
            description = "Unique identifier of the created contact",
            example = "64a1f3c2e4b0d9f3a2b1c0d7",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String contactId;


    // ==========================
    // Factory

    /**
     * Build response from a persisted PrivContact entity
     * @param contact - the saved contact
     * @return a filled response object
     */
    public static PrivContactCreationResponseItf of(PrivContact contact) {
        PrivContactCreationResponseItf r = new PrivContactCreationResponseItf();
        r.setContactId(contact.getId());
        return r;
    }


    // ==========================
    // Getters & Setters

    public String getContactId() {
        return contactId;
    }

    public void setContactId(String contactId) {
        this.contactId = contactId;
    }
}