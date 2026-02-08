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
import com.disk91.tickets.pdb.entities.sub.PrivTicketPriority;
import com.disk91.tickets.pdb.entities.sub.PrivTicketStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * PrivTicketUpdateBody - Request body used to update an existing ticket
 *
 * Dual usage:
 * - quick update - only update content
 * - full update - update anything including the llm content
 *
 */
@Tag(name = "Ticket update body", description = "Request body to update an existing ticket")
public class PrivTicketUpdateBody {

    @Schema(
            description = "Ticket Id to be updated",
            example = "1",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long id;

    @Schema(
            description = "Quick update mode only updating content",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean quickUpdate;

    // quick fields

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

    // Other fields

    @Schema(
            description = "Contextual custom fields used to add metadata to the ticket",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected List<CustomField> context = new ArrayList<>();

    @Schema(
            description = "Description intended for LLM knowledge base (Markdown)",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String llmDescription;

    @Schema(
            description = "Set ticket priority (LOW, MEDIUM, HIGH, URGENT)",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected PrivTicketPriority priority;

    @Schema(
            description = "Assign ticket to one specific support manager (login)",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String assignedTo;

    @Schema(
            description = "Optional technical context information. Not set by used but collected by frontend or smartphone application.",
            example = "free text",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String techContext = "";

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
            description = "Ticket Status (OPEN, PENDING, CLOSED, CLOSE_KB)",
            example = "OPEN",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected PrivTicketStatus status = PrivTicketStatus.OPEN;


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

    public String getTechContext() {
        return techContext;
    }

    public void setTechContext(String techContext) {
        this.techContext = techContext;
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

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public boolean isQuickUpdate() {
        return quickUpdate;
    }

    public void setQuickUpdate(boolean quickUpdate) {
        this.quickUpdate = quickUpdate;
    }

    public String getLlmDescription() {
        return llmDescription;
    }

    public void setLlmDescription(String llmDescription) {
        this.llmDescription = llmDescription;
    }

    public PrivTicketPriority getPriority() {
        return priority;
    }

    public void setPriority(PrivTicketPriority priority) {
        this.priority = priority;
    }

    public String getAssignedTo() {
        return assignedTo;
    }

    public void setAssignedTo(String assignedTo) {
        this.assignedTo = assignedTo;
    }

    public PrivTicketStatus getStatus() {
        return status;
    }

    public void setStatus(PrivTicketStatus status) {
        this.status = status;
    }
}
