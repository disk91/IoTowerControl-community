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
package com.disk91.tickets.pdb.entities;

import com.disk91.common.tools.CustomField;
import com.disk91.tickets.pdb.entities.sub.PrivTicketPriority;
import com.disk91.tickets.pdb.entities.sub.PrivTicketStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

@Entity
@Table(
        name = "tickets_tickets",
        indexes = {
                @Index(name = "idx_tic_creationMs_key", columnList = "creation_ms", unique = false),
                @Index(name = "idx_tic_status_key", columnList = "status", unique = false),
                @Index(name = "idx_tic_direct_access_token", columnList = "direct_access_token", unique = true),
        }
)
public class PrivTicket {

    // Unique ticket identifier human readable
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "ticket_seq")
    @SequenceGenerator(
            name = "ticket_seq",
            sequenceName = "ticket_seq",
            allocationSize = 1
    )
    @Column(name = "id", nullable = false, unique = true)
    protected Long id;

    // Login of the user creating the ticket
    @Column(name = "user_login", nullable = true)
    protected String userLogin;

    // Creation timestamp in milliseconds
    @Column(name = "creation_ms", nullable = false)
    protected long creationMs;

    // Closing timestamp in milliseconds (0 when open)
    @Column(name = "close_ms", nullable = false)
    protected long closedMs;

    // Ticket status (OPEN, RESP_PENDING, CLOSED, CLOSED_KB)
    @Column(name = "status", nullable = false)
    protected PrivTicketStatus status;

    // Ticket topic in Markdown format
    @Column(name = "topic", nullable = true)
    protected String topic;

    // Initial ticket content in Markdown format
    @Column(name = "content", columnDefinition = "text", nullable = true)
    protected String content;

    // Description intended for LLM knowledge base (Markdown)
    @Column(name = "llm_description", columnDefinition = "text", nullable = true)
    protected String llmDescription;

    // Custom fields providing contextual information (e.g., groups, device...)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "context", columnDefinition = "jsonb", nullable = true)
    protected java.util.List<CustomField> context;

    // Ticket priority (LOW, MEDIUM, HIGH, URGENT)
    @Column(name = "priority", nullable = true)
    protected PrivTicketPriority priority;

    // Login of the support manager assigned to the ticket
    @Column(name = "assigned_to", nullable = true)
    protected String assignedTo;

    // Token allowing direct access to the ticket for the user (reply without login)
    @Column(name = "direct_access_token", nullable = true)
    protected String directAccessToken;

    // Expiry timestamp for the direct access token
    @Column(name = "direct_access_token_expiry_ms", nullable = false)
    protected long directAccessTokenExpiryMs;

    // Expiry timestamp for the direct access token
    @Column(name = "tech_context", columnDefinition = "text", nullable = true)
    protected String techContext;

    // User Response Pending flag (user is expected to respond)
    @Column(name = "user_pending", columnDefinition = "boolean default false", nullable = false)
    protected boolean userPending = false;

    // Admin Response Pending flag (admin is expected to respond)
    @Column(name = "admin_pending", columnDefinition = "boolean default false", nullable = false)
    protected boolean adminPending = false;

    // true when ticket can be used to enrich FAQ / Knowledge base
    @Column(name = "faq_eligible", columnDefinition = "boolean default false", nullable = false)
    protected boolean faqEligible = false;

    // true when ticket can be made public in FAQ / Knowledge base
    @Column(name = "faq_public", columnDefinition = "boolean default false", nullable = false)
    protected boolean faqPublic = false;


    // ================================================================================================================

    public CustomField getCustomFieldByName(String name) {
        if (context != null) {
            for (CustomField cf : context) {
                if (cf.getName().compareTo(name) == 0) {
                    return cf;
                }
            }
        }
        return null;
    }


    // ================================================================================================================
    // Getters & Setters


    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getUserLogin() {
        return userLogin;
    }

    public void setUserLogin(String userLogin) {
        this.userLogin = userLogin;
    }

    public long getCreationMs() {
        return creationMs;
    }

    public void setCreationMs(long creationMs) {
        this.creationMs = creationMs;
    }

    public long getClosedMs() {
        return closedMs;
    }

    public void setClosedMs(long closedMs) {
        this.closedMs = closedMs;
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

    public String getAssignedTo() {
        return assignedTo;
    }

    public void setAssignedTo(String assignedTo) {
        this.assignedTo = assignedTo;
    }

    public String getDirectAccessToken() {
        return directAccessToken;
    }

    public void setDirectAccessToken(String directAccessToken) {
        this.directAccessToken = directAccessToken;
    }

    public long getDirectAccessTokenExpiryMs() {
        return directAccessTokenExpiryMs;
    }

    public void setDirectAccessTokenExpiryMs(long directAccessTokenExpiryMs) {
        this.directAccessTokenExpiryMs = directAccessTokenExpiryMs;
    }

    public String getTechContext() {
        return techContext;
    }

    public void setTechContext(String techContext) {
        this.techContext = techContext;
    }

    public boolean isUserPending() {
        return userPending;
    }

    public void setUserPending(boolean userPending) {
        this.userPending = userPending;
    }

    public boolean isAdminPending() {
        return adminPending;
    }

    public void setAdminPending(boolean adminPending) {
        this.adminPending = adminPending;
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
}
