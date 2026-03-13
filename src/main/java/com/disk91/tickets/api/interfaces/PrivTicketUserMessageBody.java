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

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * PrivTicketUserMessageBody - Add a response to a ticket, eventually close it
 */
@Tag(name = "Ticket response addition", description = "Add a response to a ticket and evntually close it")
public class PrivTicketUserMessageBody {

    @Schema(
            description = "Ticket id",
            example = "91",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long id;

    @Schema(
            description = "Response content (Markdown allowed), empty when just closing the ticket",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String content;

    @Schema(
            description = "Specific content reserved to admin, not visible by the user, used for KB usually",
            example = "...",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String adminContent;


    @Schema(
            description = "Close the ticket",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean closeTicket;

    @Schema(
            description = "Keep for KB (admin only) once closed",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean closeKb;


    @Schema(
            description = "Authorization Key for public anonymous response",
            example = "JKZ4654D",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String authKey;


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

    public boolean isCloseTicket() {
        return closeTicket;
    }

    public void setCloseTicket(boolean closeTicket) {
        this.closeTicket = closeTicket;
    }

    public String getAuthKey() {
        return authKey;
    }

    public void setAuthKey(String authKey) {
        this.authKey = authKey;
    }

    public boolean isCloseKb() {
        return closeKb;
    }

    public void setCloseKb(boolean closeKb) {
        this.closeKb = closeKb;
    }

    public String getAdminContent() {
        return adminContent;
    }

    public void setAdminContent(String adminContent) {
        this.adminContent = adminContent;
    }
}
