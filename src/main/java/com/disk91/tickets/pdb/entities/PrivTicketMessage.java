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

import java.util.List;
import java.util.UUID;

@Entity
@Table(
        name = "tickets_messages",
        indexes = {
                @Index(name = "idx_tic_creationMs_key", columnList = "creation_ms", unique = false),
                @Index(name = "idx_tic_status_key", columnList = "status", unique = false),
                @Index(name = "idx_tic_ticket_id", columnList = "ticket_id", unique = false),
        }
)
public class PrivTicketMessage {

    // Unique ticket response identifier
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, unique = true)
    protected UUID id;

    // ticket Long
    @Column(name = "ticket_id", nullable = false)
    protected Long ticketId;

    // Login of the user responding the ticket
    @Column(name = "responder_login", nullable = false)
    protected String responderLogin;

    // Creation timestamp in milliseconds
    @Column(name = "creation_ms", nullable = false)
    protected long creationMs;

    // Response ticket content in Markdown format
    @Column(name = "content", columnDefinition = "text", nullable = true)
    protected String content;

    // Description intended for LLM knowledge base (Markdown)
    @Column(name = "llm_description", columnDefinition = "text", nullable = true)
    protected String llmDescription;


    // ================================================================================================================


    // ================================================================================================================
    // Getters & Setters


    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public long getTicketId() {
        return ticketId;
    }

    public void setTicketId(long ticketId) {
        this.ticketId = ticketId;
    }

    public String getResponderLogin() {
        return responderLogin;
    }

    public void setResponderLogin(String responderLogin) {
        this.responderLogin = responderLogin;
    }

    public long getCreationMs() {
        return creationMs;
    }

    public void setCreationMs(long creationMs) {
        this.creationMs = creationMs;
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
}
