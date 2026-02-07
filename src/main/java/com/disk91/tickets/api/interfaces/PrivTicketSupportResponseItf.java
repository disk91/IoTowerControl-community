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
import com.disk91.tickets.api.interfaces.sub.PrivMessageContent;
import com.disk91.tickets.api.interfaces.sub.PrivSupportMessageContent;
import com.disk91.tickets.pdb.entities.PrivTicket;
import com.disk91.tickets.pdb.entities.sub.PrivTicketPriority;
import com.disk91.tickets.pdb.entities.sub.PrivTicketStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;


/**
 * PrivTicketSupportResponseItf - Request body used to list tickets
 */
@Tag(name = "Ticket details body", description = "Get all related ticket details for a given ticket id")
public class PrivTicketSupportResponseItf {

    @Schema(
            description = "Ticket id",
            example = "91",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long id;

    @Schema(
            description = "Ticket owner (login or email), only for admin",
            example = "john.doe@foo.bar",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String owner;

    @Schema(
            description = "Moment of creation in milliseconds since epoch",
            example = "1782026562",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long creationMs;

    @Schema(
            description = "Status of the ticket",
            example = "OPEN | CLOSED | RESP_PENDING | CLOSED_KB",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected PrivTicketStatus status;


    @Schema(
            description = "Ticket short title (Markdown allowed)",
            example = "Cannot connect to my sensor",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String topic;

    @Schema(
            description = "Response content (Markdown allowed), empty when just closing the ticket",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String content;

    @Schema(
            description = "Specific content reserved for KB and LLM RAG, not visible by the user",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String llmDescription;

    @Schema(
            description = "Custom field, free to use for any contextual information (e.g., groups, device...) reserved for KB and LLM RAG, not visible by the user",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected List<CustomField> context;


    @Schema(
            description = "Ticket priority (LOW, MEDIUM, HIGH, URGENT)",
            example = "LOW",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected PrivTicketPriority priority;

    @Schema(
            description = "Support manager assigned to the ticket (login) only for admin",
            example = "john.doe@foo.bar",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String assignedToLogin;

    @Schema(
            description = "Support manager assigned to the ticket (full name) only for admin",
            example = "john.doe@foo.bar",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String assignedToFullName;

    @Schema(
            description = "Other element of the tickets context, related to technical context, used for KB",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String techContext;

    @Schema(
            description = "True when ticket can be used to enrich FAQ / Knowledge base. Reserved to support managers.",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean faqEligible = false;

    @Schema(
            description = "True when ticket can be made public in FAQ / Knowledge base. Reserved to support managers.",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean faqPublic = false;


    @Schema(
            description = "List of responses & replies to the ticket",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected List<PrivSupportMessageContent> responses;


    // ==========================
    // Constructors

    public static PrivTicketSupportResponseItf initFromTicket(
            PrivTicket ticket,
            String owerFullName,
            String assignedToFullName
    ) {
        PrivTicketSupportResponseItf t = new PrivTicketSupportResponseItf();
        t.setId(ticket.getId());
        t.setOwner(ticket.getUserLogin());
        if ( owerFullName != null ) {
            t.setOwner(owerFullName);
        }
        t.setCreationMs(ticket.getCreationMs());
        t.setStatus(ticket.getStatus());
        t.setTopic(ticket.getTopic());
        t.setContent(ticket.getContent());
        t.setLlmDescription(ticket.getLlmDescription());
        t.setContext(new ArrayList<>());
        if ( ticket.getContext() != null ) {
            for (CustomField cf : ticket.getContext()) {
                t.getContext().add(cf.clone());
            }
        }
        t.setPriority(ticket.getPriority());
        t.setAssignedToLogin(ticket.getAssignedTo());
        t.setAssignedToFullName("John Doe");
        if( assignedToFullName != null ) {
            t.setAssignedToFullName(assignedToFullName);
        }
        t.setTechContext(ticket.getTechContext());
        t.setFaqEligible(ticket.isFaqEligible());
        t.setFaqPublic(ticket.isFaqPublic());
        t.setResponses(new ArrayList<>());
        return t;
    }


    // ==========================
    // Getters & Setters


    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public long getCreationMs() {
        return creationMs;
    }

    public void setCreationMs(long creationMs) {
        this.creationMs = creationMs;
    }

    public PrivTicketStatus getStatus() {
        return status;
    }

    public void setStatus(PrivTicketStatus status) {
        this.status = status;
    }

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

    public String getLlmDescription() {
        return llmDescription;
    }

    public void setLlmDescription(String llmDescription) {
        this.llmDescription = llmDescription;
    }

    public List<CustomField> getContext() {
        return context;
    }

    public void setContext(List<CustomField> context) {
        this.context = context;
    }

    public PrivTicketPriority getPriority() {
        return priority;
    }

    public void setPriority(PrivTicketPriority priority) {
        this.priority = priority;
    }

    public String getAssignedToLogin() {
        return assignedToLogin;
    }

    public void setAssignedToLogin(String assignedToLogin) {
        this.assignedToLogin = assignedToLogin;
    }

    public String getAssignedToFullName() {
        return assignedToFullName;
    }

    public void setAssignedToFullName(String assignedToFullName) {
        this.assignedToFullName = assignedToFullName;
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

    public List<PrivSupportMessageContent> getResponses() {
        return responses;
    }

    public void setResponses(List<PrivSupportMessageContent> responses) {
        this.responses = responses;
    }
}
