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

import java.util.UUID;

/**
 * PrivTicketUpdateMessageBody - Add a response to a ticket, eventually close it
 */
@Tag(name = "Ticket response modification", description = "Modify an existing response")
public class PrivTicketUpdateMessageBody {

    @Schema(
            description = "Ticket id",
            example = "91",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long id;

    @Schema(
            description = "Message id",
            example = "91",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected UUID messageId;

    @Schema(
            description = "Response content (Markdown allowed)",
            example = "...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String content;

    @Schema(
            description = "True when the llmcontent field is used",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean withLlmContent;

    @Schema(
            description = "Specific content reserved to admin, not visible by the user, used for KB usually",
            example = "...",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String llmContent;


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

    public boolean isWithLlmContent() {
        return withLlmContent;
    }

    public void setWithLlmContent(boolean withLlmContent) {
        this.withLlmContent = withLlmContent;
    }

    public String getLlmContent() {
        return llmContent;
    }

    public void setLlmContent(String llmContent) {
        this.llmContent = llmContent;
    }

    public UUID getMessageId() {
        return messageId;
    }

    public void setMessageId(UUID messageId) {
        this.messageId = messageId;
    }
}
