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

@Tag( name = "Tickets access for support manager", description = "Api dedicated to support managers" )
@CrossOrigin
@RequestMapping(value = "/tickets/1.0/support")
@RestController
public class PrivTicketsSupportApi {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivTicketsService ticketsService;


    /**
     * List tickets last open tickets with a limit of numbers of tickets returned & page selection
     * Possible options to search a ticket by number or title keywords Ability to search in open and closed tickets
     *
     * This endpoint allows a logged user with support manager rights to list tickets based on some search criteria.
     * Returns a summary of the tickets found, not the full ticket with responses.
     *
     */
    @Operation(
            summary = "List tickets.",
            description = "List tickets last open tickets with a limit of numbers of tickets returned & page selection " +
                    "Possible options to search a ticket by number or title keywords Ability to search in open and closed tickets. " +
                    "This endpoint allows a logged user with support manager rights to list tickets based on some search criteria. " +
                    "Returns a summary of the tickets found, not the full ticket with responses. " +
                    "The ROLE_SUPPORT_MANAGER is required to access this endpoint.",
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
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_MANAGER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getListTickets(
            HttpServletRequest request,
            @Parameter(required = false, name = "closed", description = "show closed tickets, as well, when true")
            @RequestParam("closed") Optional<String> closed,
            @Parameter(required = false, name = "pageSize", description = "max number of element to be returned")
            @RequestParam("pageSize") Optional<Integer> pageSize,
            @Parameter(required = false, name = "pageNumber", description = "Page to display")
            @RequestParam("pageNumber") Optional<Integer> pageNumber,
            @Parameter(required = false, name = "searchCriteria", description = "search keyword or ticket number")
            @RequestParam("searchCriteria") Optional<String> searchCriteria
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            List<PrivTicketAbstractResponseItf> tickets = ticketsService.listSupportTickets(
                    requester,
                    closed.isPresent() && closed.get().equalsIgnoreCase("true"),
                    pageSize.orElse(20),
                    pageNumber.orElse(0),
                    searchCriteria.orElse(""),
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
     * Get One ticket and the associated response. The ticket information ar all retrieved as this endpoint is
     * used by admin, and it is used to modify the metadata information related to the ticket.
     *
     * Only Support Manager can access this endpoint
     *
     */
    @Operation(
            summary = "Get one ticket details with associated responses.",
            description = "Get One ticket and the associated response. The ticket information ar all retrieved as this endpoint is " +
                    "used by admin, and it is used to modify the metadata information related to the ticket. " +
                    "The ROLE_SUPPORT_MANAGER is required to access this endpoint.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ticket Details", content = @Content(schema = @Schema(implementation = PrivTicketSupportResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/{ticketId}/",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_MANAGER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getOneTickets(
            HttpServletRequest request,
            @Parameter(required = true, name = "ticketId", description = "Id of the ticket to get details for")
            @PathVariable("ticketId") long ticketId
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            PrivTicketSupportResponseItf ticket = ticketsService.getOneSupportTicket(
                    requester,
                    ticketId,
                    request
            );
            return new ResponseEntity<>(ticket, HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }



    /**
     * Ticket modification by support manager
     *
     * This endpoint allows a support manager to modify the content of a ticket that was created.
     * It can be used for a quick change or for a more in-depth modification in a general edit.
     *
     */
    @Operation(
            summary = "Ticket modification by support manager.",
            description = "This endpoint allows a support manager to modify the content of a ticket that was created. " +
                    "It can be used for a quick change or for a more in-depth modification in a general edit. User needs to be " +
                    "logged with ROLE_SUPPORT_USER to access this endpoint.",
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
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_MANAGER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putUpdateTicket(
            HttpServletRequest request,
            @RequestBody(required = true) PrivTicketUpdateBody body
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            ticketsService.managerUpdateTicket(requester, body, request);
            return new ResponseEntity<>(ActionResult.OK("tickets-ticket-updated"), HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }


    /**
     * Ticket Message modification by support manager
     *
     * This endpoint allows a support manager to modify the content of a ticket message that was created.
     * It can be used for a quick change or for a more in-depth modification in a general edit.
     *
     */
    @Operation(
            summary = "Ticket Message modification by support manager.",
            description = "This endpoint allows a support manager to modify the content of a ticket message that was created. " +
                    "It can be used for a quick change or for a more in-depth modification in a general edit. User needs to be " +
                    "logged with ROLE_SUPPORT_USER to access this endpoint.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ticket Message updated", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/message",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_MANAGER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putUpdateTicketMessage(
            HttpServletRequest request,
            @RequestBody(required = true) PrivTicketUpdateMessageBody body
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            ticketsService.managerUpdateTicketMessage(requester, body, request);
            return new ResponseEntity<>(ActionResult.OK("tickets-ticket-updated"), HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }


    /**
     * Get the list of the support Manager, this is to have the list of user we can assign a ticket.
     * Only Support Manager can access this endpoint
     *
     */
    @Operation(
            summary = "Get list of support managers.",
            description = "Get the list of the support Manager, this is to have the list of user we can assign a ticket. " +
                    "The ROLE_SUPPORT_MANAGER is required to access this endpoint.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Support Manager list",
                            content = @Content(array = @ArraySchema(schema = @Schema( implementation = PrivTicketSupportManagersResponseItf.class)))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/managers",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_MANAGER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getManagersList(
            HttpServletRequest request
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            List<PrivTicketSupportManagersResponseItf> managers = ticketsService.getSupportManagers(
                    requester,
                    request
            );
            return new ResponseEntity<>(managers, HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Get a response proposed by AI using the knowledge base and the content of the ticket.
     * This endpoint is used to provide a proposal of response to the support manager
     *
     */
    @Operation(
            summary = "Get a AI response.",
            description = "Get a response proposed by AI using the knowledge base and the content of the ticket. " +
                    "The ROLE_SUPPORT_MANAGER is required to access this endpoint.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ai Response", content = @Content(schema = @Schema(implementation = PrivTicketAiResponseResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/{ticketId}/ai",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_MANAGER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getAiResponse(
            HttpServletRequest request,
            @Parameter(required = true, name = "ticketId", description = "Id of the ticket to get response proposed for")
            @PathVariable("ticketId") long ticketId
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            PrivTicketAiResponseResponseItf resp = ticketsService.getAiResponse(
                    requester,
                    ticketId,
                    request
            );
            return new ResponseEntity<>(resp, HttpStatus.OK);
        } catch (ITParseException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        }
    }

}
