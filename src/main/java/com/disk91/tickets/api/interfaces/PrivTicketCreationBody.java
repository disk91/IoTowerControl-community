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
package com.disk91.tickets.api.interfaces;

import com.disk91.common.tools.CustomField;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * PrivTicketCreationBody - Request body used to create a new ticket
 *
 * Fields:
 * - topic: optional short title for the ticket (Markdown allowed)
 * - content: required ticket content in Markdown
 * - context: optional list of contextual custom fields (json style)
 */
@Tag(name = "Ticket creation body", description = "Request body to create a new ticket")
public class PrivTicketCreationBody {

    @Schema(
            description = "Ticket short title (Markdown allowed)",
            example = "Cannot connect to my sensor",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String topic;

    @Schema(
            description = "Ticket content in Markdown",
            example = "I have a problem connecting to...\nPlease see logs attached.",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String content;

    @Schema(
            description = "Contextual custom fields used to add metadata to the ticket",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected List<CustomField> context = new ArrayList<>();

    @Schema(
            description = "Anonymous user email (if not logged in) empty if logged in",
            example = "john.doe@foo.bar",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String email;

    @Schema(
            description = "Optional technical context information. Not set by used but collected by frontend or smartphone application.",
            example = "free text",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String techContext = "";

    @Schema(
            description = "Confirmation code to validate ticket creation for public users",
            example = "backendReturned code",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String confirmationCode;

    @Schema(
            description = "True when ticket can be used to enrich FAQ / Knowledge base. Reserved to support managers.",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean faqEligible = false;

    @Schema(
            description = "True when ticket can be made public in FAQ / Knowledge base. Reserved to support managers.",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean faqPublic = false;

    @Schema(
            description = "Optional LLM context information to help LLM to better understand the ticket and provide better answers to users.",
            example = "free text",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String llmContent = "";


    // ==========================
    // Constructors


    // ==========================
    // Getters & Setters


    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public List<CustomField> getContext() {
        return context;
    }

    public void setContext(List<CustomField> context) {
        this.context = context;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getTechContext() {
        return techContext;
    }

    public void setTechContext(String techContext) {
        this.techContext = techContext;
    }

    public String getConfirmationCode() {
        return confirmationCode;
    }

    public void setConfirmationCode(String confirmationCode) {
        this.confirmationCode = confirmationCode;
    }

    public boolean isFaqEligible() {
        return faqEligible;
    }

    public void setFaqEligible(boolean faqEligible) {
        this.faqEligible = faqEligible;
    }

    public boolean isFaqPublic() {
        return faqPublic;
    }

    public void setFaqPublic(boolean faqPublic) {
        this.faqPublic = faqPublic;
    }

    public String getLlmContent() {
        return llmContent;
    }

    public void setLlmContent(String llmContent) {
        this.llmContent = llmContent;
    }
}
