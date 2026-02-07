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

import com.disk91.tickets.pdb.entities.PrivTicket;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;


/**
 * PrivTicketAbstractBody - Request body used to list tickets
 */
@Tag(name = "Ticket abstract body", description = "Use for the list of tickets")
public class PrivTicketAbstractResponseItf {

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
            description = "Ticket short title (Markdown allowed)",
            example = "Cannot connect to my sensor",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String topic;

    @Schema(
            description = "Moment of creation in milliseconds since epoch",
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
            description = "A response of Admin has been posted and is waiting for your feedback",
            example = "true",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean userPending;

    @Schema(
            description = "A response of User has been posted and is waiting for admin feedback",
            example = "true",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean adminPending;


    @Schema(
            description = "Total items count for pagination",
            example = "10",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int countItems;


    // ==========================
    // Constructors

    public static PrivTicketAbstractResponseItf initFromTicket(PrivTicket ticket) {
        return PrivTicketAbstractResponseItf.initFromTicket(ticket, "", false,0);
    }

    public static PrivTicketAbstractResponseItf initFromTicket(PrivTicket ticket, String owner, boolean forAdmin, int totalCount) {
        PrivTicketAbstractResponseItf t = new PrivTicketAbstractResponseItf();
        t.setId(ticket.getId());
        t.setTopic(ticket.getTopic());
        t.setCreationMs(ticket.getCreationMs());
        if ( !forAdmin ) {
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
        } else t.setStatus(ticket.getStatus().name());
        t.setUserPending(ticket.isUserPending());
        t.setAdminPending(ticket.isAdminPending());
        t.setCountItems(totalCount);
        t.setOwner(owner);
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

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public long getCreationMs() {
        return creationMs;
    }

    public void setCreationMs(long creationMs) {
        this.creationMs = creationMs;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public boolean isUserPending() {
        return userPending;
    }

    public void setUserPending(boolean userPending) {
        this.userPending = userPending;
    }

    public int getCountItems() {
        return countItems;
    }

    public void setCountItems(int countItems) {
        this.countItems = countItems;
    }

    public boolean isAdminPending() {
        return adminPending;
    }

    public void setAdminPending(boolean adminPending) {
        this.adminPending = adminPending;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }
}
