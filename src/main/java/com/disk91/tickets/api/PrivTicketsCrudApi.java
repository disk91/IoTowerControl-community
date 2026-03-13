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
package com.disk91.tickets.api;

import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.tickets.api.interfaces.*;
import com.disk91.tickets.pdb.entities.PrivTicket;
import com.disk91.tickets.services.PrivTicketsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;

@Tag( name = "Tickets management", description = "CRUD operation on tickets" )
@CrossOrigin
@RequestMapping(value = "/tickets/1.0/ticket")
@RestController
public class PrivTicketsCrudApi {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivTicketsService ticketsService;

    /**
     * Create a new ticket
     *
     * This endpoint allows a logged user with the right to create tickets to create a new ticket.
     * The ticket content must be Markdown. Basic validation is performed at the API layer to reject
     * empty content or HTML/script tags embedded in the content.
     */
    @Operation(
            summary = "Create a new ticket.",
            description = "This allows a connected user with the role ROLE_SUPPORT_USER to create a ticket. " +
                          "This tickets contains Markdown content and will be validated or rejected based on basic validation rules. " +
                          "Ticket creation will start a ticket processing workflow.",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Ticket created", content = @Content(schema = @Schema(implementation = PrivTicketCreationResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "",
            produces = "application/json",
            method = RequestMethod.POST
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_USER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postCreateTicket(
            HttpServletRequest request,
            @RequestBody(required = true) PrivTicketCreationBody body
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            // Delegate creation to the service
            PrivTicket t = ticketsService.createTicket(requester, body, request);
            PrivTicketCreationResponseItf r = new PrivTicketCreationResponseItf();
            r.setTicketId(t.getId());
            r.setConfirmationCode("");
            return new ResponseEntity<>(r, HttpStatus.CREATED);
        } catch (ITParseException  | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        } catch (Exception e) {
            log.error("[tickets] Unexpected error while creating ticket: {}", e.getMessage(), e);
            return new ResponseEntity<>(ActionResult.BADREQUEST("tickets-creation-failed"), HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * List user owned tickets open or any status depending on param
     *
     * This endpoint allows a logged user to list all his own tickets ( tickets created by the user ). This list does not
     * come with the associated response, the response will be provided when query a single ticket details.
     * This just returns title and status of the tickets.
     *
     */
    @Operation(
            summary = "List my own tickets.",
            description = "This endpoint allows a logged user to list all his own tickets ( tickets created by the user ). This list does not " +
                    "come with the associated response, the response will be provided when query a single ticket details. " +
                    "This just returns title and status of the tickets. As an option, your can get also closed tickets. No need to be a ROLE_SUPPORT_USER so " +
                    "users can access past tickets.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Tickets list",
                            content = @Content(array = @ArraySchema(schema = @Schema( implementation = PrivTicketAbstractResponseItf.class)))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getListTickets(
            HttpServletRequest request,
            @Parameter(required = false, name = "closed", description = "show closed tickets, as well, when true")
            @RequestParam("closed") Optional<String> closed
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            List<PrivTicketAbstractResponseItf> tickets = ticketsService.listTickets(
                    requester,
                    closed.isPresent() && closed.get().equalsIgnoreCase("true"),
                    request
            );
            return new ResponseEntity<>(tickets, HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }


    /**
     * Get one ticket detail, the ticket must be owned by the user, this is enduser ticket view
     *
     * This endpoint returns the information related to a single ticker with exchange history
     * Only the public information are returned, internal notes are not provided here.
     *
     */
    @Operation(
            summary = "Single ticket user details",
            description = "This endpoint allows to get detail on a ticket created by the user. " +
                    "The ticket details include the exchange history. Only public information are returned, internal notes are not provided here. " +
                    "No need to be a ROLE_SUPPORT_USER so users can access their own,old, tickets.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ticket details", content = @Content(schema = @Schema(implementation = PrivTicketUserDetailResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/{ticketId}/",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getTicketDetails(
            HttpServletRequest request,
            @Parameter(required = true, name = "ticketId", description = "Id of the ticket to get details for")
            @PathVariable("ticketId") long ticketId
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
                PrivTicketUserDetailResponseItf ticket = ticketsService.getOneUserTicket(
                    requester,
                    ticketId,
                    request
            );
            return new ResponseEntity<>(ticket, HttpStatus.OK);
        } catch (ITParseException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Add a message to an existing ticket owned by the user
     *
     * This endpoint allows a logged user with the right to update a tickets to add a new response.
     * The message content must be Markdown. Basic validation is performed at the API layer to reject
     * empty content or HTML/script tags embedded in the content.
     * It is also possible to close the ticket that way.
     */
    @Operation(
            summary = "Add response to a ticket & close.",
            description = "This allows a connected user with the role ROLE_SUPPORT_USER to update a ticket adding a message. " +
                    "This message contains Markdown content and will be validated or rejected based on basic validation rules. " +
                    "Message addition will continue the ticket processing workflow it's also the way to close the ticket.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ticket updated", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_USER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putUpdateTicket(
            HttpServletRequest request,
            @RequestBody(required = true) PrivTicketUserMessageBody body
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            // Delegate creation to the service
            ticketsService.addMessageOrClose(requester, body, request);
            return new ResponseEntity<>(ActionResult.OK("tickets-ticket-updated"), HttpStatus.CREATED);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Get the number of pending tickets
     *
     * This endpoint is accessible to any user and returns the number of pending tickets where the user have an action
     * this is related to the end-user open tickets waiting for a response of the total number open and waiting for an
     * admin response.
     * It also returns the number of open tickets affected to a given admin for affected tickets
     *
     */
    @Operation(
            summary = "Count pending and affected tickets.",
            description = "This endpoint is accessible to any user and returns the number of pending tickets where the user have an action " +
                    "this is related to the end-user open tickets waiting for a response of the total number open and waiting for an admin response. " +
                    "It also returns the number of open tickets affected to a given admin for affected tickets. No need to have a support role to simplify front.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ticket count", content = @Content(schema = @Schema(implementation = PrivTicketPendingResponseItf.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/pending",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getTicketPending(
            HttpServletRequest request
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            PrivTicketPendingResponseItf ticket = ticketsService.countPendingAndAssignedTickets(
                    requester,
                    request
            );
            return new ResponseEntity<>(ticket, HttpStatus.OK);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }



}
