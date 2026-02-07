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
package com.disk91.tickets.api.interfaces.sub;

import com.disk91.tickets.pdb.entities.PrivTicketMessage;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;


/**
 * PrivSupportMessageContent - One of the reply message with all admin fields
 */
@Tag(name = "Ticket Reply Message", description = "One of the message reply")
public class PrivSupportMessageContent {

    @Schema(
            description = "Reply id",
            example = "91",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String id;

    @Schema(
            description = "Response date in milliseconds since epoch",
            example = "1782345632",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long creationMs;

    @Schema(
            description = "Ticket message content (Markdown allowed)",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String content;


    @Schema(
            description = "Responder login",
            example = "CA76...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String responderLogin;

    @Schema(
            description = "Responder full name when available",
            example = "John Doe",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String responderFullName;


    @Schema(
            description = "Element for LLM that will replace the content in RAG context (markdown)",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String llmDescription;


    // ==========================
    // Constructors

    public static PrivSupportMessageContent initFromMessage(String respFullName, PrivTicketMessage mess) {
        PrivSupportMessageContent t = new PrivSupportMessageContent();
        t.setId(mess.getId().toString());
        t.setCreationMs(mess.getCreationMs());
        t.setContent(mess.getContent());
        t.setLlmDescription(mess.getLlmDescription());
        t.setResponderLogin(mess.getResponderLogin());
        t.setResponderFullName(respFullName);
        return t;
    }

    // ==========================
    // Getters & Setters


    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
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

    public String getResponderLogin() {
        return responderLogin;
    }

    public void setResponderLogin(String responderLogin) {
        this.responderLogin = responderLogin;
    }

    public String getResponderFullName() {
        return responderFullName;
    }

    public void setResponderFullName(String responderFullName) {
        this.responderFullName = responderFullName;
    }

    public String getLlmDescription() {
        return llmDescription;
    }

    public void setLlmDescription(String llmDescription) {
        this.llmDescription = llmDescription;
    }
}
