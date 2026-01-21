package com.disk91.tickets.api.interfaces;

import com.disk91.common.tools.CustomField;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * PrivTicketCreationResponseItf - Response for ticket creation
 *
 */
@Tag(name = "Ticket creation response", description = "Response returned on success when a ticket is created")
public class PrivTicketCreationResponseItf {

    @Schema(
            description = "Ticket ID user can use in communication later, set when the ticket has been created",
            example = "91",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected long ticketId;


    @Schema(
            description = "Confirmation code to validate ticket creation for public users, set for public creation only",
            example = "backendReturned code",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String confirmationCode;


    // ==========================
    // Constructors


    // ==========================
    // Getters & Setters


    public long getTicketId() {
        return ticketId;
    }

    public void setTicketId(long ticketId) {
        this.ticketId = ticketId;
    }

    public String getConfirmationCode() {
        return confirmationCode;
    }

    public void setConfirmationCode(String confirmationCode) {
        this.confirmationCode = confirmationCode;
    }
}
