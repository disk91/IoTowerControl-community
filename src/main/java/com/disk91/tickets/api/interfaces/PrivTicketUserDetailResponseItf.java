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

import com.disk91.tickets.api.interfaces.sub.PrivMessageContent;
import com.disk91.tickets.pdb.entities.PrivTicket;
import com.disk91.tickets.pdb.entities.PrivTicketMessage;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.Column;

import java.util.List;


/**
 * PrivTicketUserDetailResponseItf - One ticket content and replies
 */
@Tag(name = "Ticket content & replies", description = "The ticket content and its replies")
public class PrivTicketUserDetailResponseItf {

    @Schema(
            description = "Ticket id",
            example = "91",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long id;


    @Schema(
            description = "Ticket content (Markdown allowed)",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String content;

    @Schema(
            description = "Creation timestamp (MS since epoch)",
            example = "1782026562",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long creationMs;

    @Schema(
            description = "Status of the ticket",
            example = "OPEN | CLOSED",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String status;


    @Schema(
            description = "List of responses & replies to the ticket",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected List<PrivMessageContent> responses;


    // ==========================
    // Constructors

    public static PrivTicketUserDetailResponseItf initFromTicketandMessages(PrivTicket ticket, List<PrivTicketMessage> messages) {
        PrivTicketUserDetailResponseItf t = new PrivTicketUserDetailResponseItf();
        t.setId(ticket.getId());
        t.setContent(ticket.getContent());
        t.setCreationMs(ticket.getCreationMs());
        switch (ticket.getStatus()) {
            case OPEN:
            case RESP_PENDING:
                t.setStatus("OPEN");
                break;
            case CLOSED:
            case CLOSED_KB:
                t.setStatus("CLOSED");
                break;
        }
        t.setResponses( new java.util.ArrayList<PrivMessageContent>() );
        if ( messages != null ) {
            for (PrivTicketMessage mess : messages) {
                t.getResponses().add(PrivMessageContent.initFromMessage(ticket.getUserLogin(),mess));
            }
        }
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

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public long getCreationMs() {
        return creationMs;
    }

    public void setCreationMs(long creationMs) {
        this.creationMs = creationMs;
    }

    public List<PrivMessageContent> getResponses() {
        return responses;
    }

    public void setResponses(List<PrivMessageContent> responses) {
        this.responses = responses;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
