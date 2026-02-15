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

import com.disk91.common.interfaces.llm.LlmQueryResponseItf;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;


/**
 * PrivTicketAiResponseResponseItf - AI generated repone to ticket
 */
@Tag(name = "AI Ticket response", description = "Ai proposal for a ticket response")
public class PrivTicketAiResponseResponseItf {

    @Schema(
            description = "The LLM generated response",
            example = "To configure your device, follow these steps...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String response;

    @Schema(
            description = "List of source document identifiers used for the response",
            example = "[\"doc-123\", \"doc-456\"]",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected List<String> sources;

    @Schema(
            description = "Processing time in milliseconds",
            example = "1250",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long processingTimeMs;

    // ==========================
    // Constructors

    public static PrivTicketAiResponseResponseItf initFromLlmQueryResponseItf(LlmQueryResponseItf resp) {
        PrivTicketAiResponseResponseItf t = new PrivTicketAiResponseResponseItf();
        t.setResponse(resp.getResponse());
        t.setSources(resp.getSources());
        t.setProcessingTimeMs(resp.getProcessingTimeMs());
        return t;
    }

    // ==========================
    // Getters & Setters


    public String getResponse() {
        return response;
    }

    public void setResponse(String response) {
        this.response = response;
    }

    public List<String> getSources() {
        return sources;
    }

    public void setSources(List<String> sources) {
        this.sources = sources;
    }

    public long getProcessingTimeMs() {
        return processingTimeMs;
    }

    public void setProcessingTimeMs(long processingTimeMs) {
        this.processingTimeMs = processingTimeMs;
    }
}
