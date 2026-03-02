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
 * PrivTicketAbstractBody - Request body used to list FAQ tickets
 */
@Tag(name = "Ticket abstract body", description = "Use for the list of faq tickets")
public class PrivTicketFaqResponseItf {

    @Schema(
            description = "Faq id",
            example = "1",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long id;

    @Schema(
            description = "Faq Title (Markdown)",
            example = "How to register ?",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String topic;

    @Schema(
            description = "Faq Content (Markdown)",
            example = "First you need to ...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String content;

    @Schema(
            description = "Total number of faq tickets in the system (for pagination)",
            example = "5",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int totalFaq;

    // ==========================

    public static PrivTicketFaqResponseItf initFromTicket(PrivTicket ticket, int totalFaq) {
        PrivTicketFaqResponseItf t = new PrivTicketFaqResponseItf();
        t.setId(ticket.getId());
        t.setTopic(ticket.getTopic());
        t.setContent(ticket.getContent());
        t.setTotalFaq(totalFaq);
        return t;
    }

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

    public int getTotalFaq() {
        return totalFaq;
    }

    public void setTotalFaq(int totalFaq) {
        this.totalFaq = totalFaq;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }
}
