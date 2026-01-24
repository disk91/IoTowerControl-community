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
import com.disk91.tickets.api.interfaces.PrivTicketAbstractResponseItf;
import com.disk91.tickets.api.interfaces.PrivTicketCreationBody;
import com.disk91.tickets.api.interfaces.PrivTicketCreationResponseItf;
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
            return new ResponseEntity<>(ActionResult.BADREQUEST("ticket-creation-failed"), HttpStatus.BAD_REQUEST);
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


}
