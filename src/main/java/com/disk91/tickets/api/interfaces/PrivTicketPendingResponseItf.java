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

import java.util.List;


/**
 * PrivTicketPendingResponseItf - Returns the number of tickets pending for the user, and for admin the number of tickets
 * personally assigned
 */
@Tag(name = "Tickets pending", description = "Get the number of pending and assigned tickets for the user")
public class PrivTicketPendingResponseItf {

    @Schema(
            description = "Number of tickets pending for the user",
            example = "2",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int pending;


    @Schema(
            description = "Number of tickets assigned (for managers)",
            example = "1",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int assigned;


    // ==========================
    // Constructors

    // ==========================
    // Getters & Setters


    public int getPending() {
        return pending;
    }

    public void setPending(int pending) {
        this.pending = pending;
    }

    public int getAssigned() {
        return assigned;
    }

    public void setAssigned(int assigned) {
        this.assigned = assigned;
    }
}
