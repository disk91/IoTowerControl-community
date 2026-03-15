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
import com.disk91.common.tools.HexCodingTools;
import com.disk91.common.tools.RandomString;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITOverQuotaException;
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

@Tag( name = "Tickets public management", description = "Operation w/o authentication required" )
@CrossOrigin
@RequestMapping(value = "/tickets/1.0/public")
@RestController
public class PrivTicketsPublicApi {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivTicketsService ticketsService;

    /**
     * Create a new ticket w/o being authenticated
     *
     * This endpoint allows an anonymous user to create a new ticket. the ticket contains Markdown content and requires
     * an email. The ticket creation is a two phase process where the user must confirm the ticket creation with a code
     * returned by this endpoint. Not a large security but avoid dumb bots to create tickets.
     * When a misusage is identified, the response will be like a success to avoid giving information to attackers.
     *
     */
    @Operation(
            summary = "Create a new ticket.",
            description = "This allows an anonymous user to create a ticket. " +
                          "This tickets contains Markdown content and will be validated or rejected based on basic validation rules. " +
                          "Ticket creation requires a two step call, first get a code to be added to the second call to confirm the creation. ",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ticket accepted", content = @Content(schema = @Schema(implementation = PrivTicketCreationResponseItf.class))),
                    @ApiResponse(responseCode = "201", description = "Ticket created", content = @Content(schema = @Schema(implementation = PrivTicketCreationResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/create",
            produces = "application/json",
            method = RequestMethod.POST
    )
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postCreatePublicTicket(
            HttpServletRequest request,
            @RequestBody(required = true) PrivTicketCreationBody body
    ) {
        try {
            // Delegate creation to the service
            PrivTicketCreationResponseItf r = ticketsService.createPublicTicket(body, request, 30000L);
            if ( r.getTicketId() == 0 ) return new ResponseEntity<>(r, HttpStatus.OK);
            else return new ResponseEntity<>(r, HttpStatus.CREATED);
        } catch (ITParseException  | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            if ( body.getConfirmationCode().isEmpty() ) {
                // first step
                PrivTicketCreationResponseItf r= new PrivTicketCreationResponseItf();
                r.setTicketId(0);
                r.setConfirmationCode(HexCodingTools.getRandomHexString(8).toUpperCase());
                return new ResponseEntity<>(r, HttpStatus.OK);
            } else {
                // second step with invalid code
                PrivTicketCreationResponseItf r= new PrivTicketCreationResponseItf();
                r.setTicketId(ticketsService.getNextFakeTicketId());
                return new ResponseEntity<>(r, HttpStatus.CREATED);
            }
        } catch (Exception e) {
            log.error("[tickets] Unexpected error while creating ticket: {}", e.getMessage(), e);
            return new ResponseEntity<>(ActionResult.BADREQUEST("tickets-creation-failed"), HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Get an anonymous created ticket content & response with an associated validation code.
     *
     * This endpoint return 1 ticket content and the associated responses. The user can read the response and
     * add another response to complete the ticket. Ticket key required to post the response. Ticket key rotates on
     * every response.
     */
    @Operation(
            summary = "One public anonymous tickets.",
            description = "This allows an anonymous user access a ticket using the access key (its own ticket normally). " +
                    "This endpoint return 1 ticket content and the associated responses. The user can read the response the" +
                    "access to the ticket is authorized with an access key. ",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Ticket", content = @Content(schema = @Schema(implementation = PrivTicketFaqResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/ticket",
            produces = "application/json",
            method = RequestMethod.GET
    )
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getPublicTicket(
            HttpServletRequest request,
            @Parameter(required = true, name = "ticketId", description = "The ticket you want to access", example = "42") @RequestParam("ticketId") int ticketId,
            @Parameter(required = true, name = "accessKey", description = "Key to access the ticket", example = "Abcdef1234") @RequestParam("accessKey") String accessKey
    ) {
        try {
            PrivTicketUserDetailResponseItf r = ticketsService.getOneAnonymousTicket(
                    accessKey,
                    ticketId,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITOverQuotaException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.GONE);
        }
    }

    /**
     * Add a response to an existing message in a ticket associated with a validation code.
     *
     * This endpoint add a response to an existing ticket using a validation code to Authorize the access to the ticket.
     */
    @Operation(
            summary = "One public anonymous tickets.",
            description = "This allows an anonymous user access a ticket using the access key (its own ticket normally). " +
                    "This endpoint return 1 ticket content and the associated responses. The user can read the response the" +
                    "access to the ticket is authorized with an access key. ",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Response accepted", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/ticket",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putPublicTicket(
            HttpServletRequest request,
            @RequestBody(required = true) PrivTicketUserMessageBody body
    ) {
        try {
            ticketsService.addMessageOrClose(
                    null,
                    body,
                    request
            );
            return new ResponseEntity<>(ActionResult.OK("tickets-new-response-added"), HttpStatus.OK);
        } catch (ITParseException | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Get the public FAQ ticket list
     *
     * This endpoint returns the list of FAQ tickets that are public and can be display w/o being logger like on a
     * website. FAQ tickets are special tickets that are created by support manager and contains information for users
     * even not identified.
     *
     */
    @Operation(
            summary = "List the public FAQ tickets.",
            description = "This allows an anonymous user access the FAQ information. " +
                    "This endpoint returns the list of FAQ tickets that are public and can be display w/o being logger like on a website. " +
                    "FAQ tickets are special tickets that are created by support manager and contains information for users even not identified." +
                    "FAQ contains Markdown content. You can specify a page and a page size.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "FAQ entries list",
                            content = @Content(array = @ArraySchema(schema = @Schema( implementation = PrivTicketFaqResponseItf.class)))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/faq",
            produces = "application/json",
            method = RequestMethod.GET
    )
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getPublicFaq(
            HttpServletRequest request,
            @Parameter(required = false, name = "page", description = "Page number starting at 0", example = "0") @RequestParam("page") Optional<Integer> page,
            @Parameter(required = false, name = "size", description = "Page size", example = "10") @RequestParam("size") Optional<Integer> size
    ) {
        try {
            List<PrivTicketFaqResponseItf> r = ticketsService.listFaqTickets(null, request, size.orElse(10), page.orElse(0));
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        }
    }

}
