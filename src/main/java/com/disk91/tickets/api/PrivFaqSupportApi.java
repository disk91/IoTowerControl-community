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

@Tag( name = "FAQ api", description = "Api dedicated to faq sub-feature for tickets" )
@CrossOrigin
@RequestMapping(value = "/tickets/1.0/faq")
@RestController
public class PrivFaqSupportApi {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivTicketsService ticketsService;


    /**
     * Create a new faq ticket
     *
     * This endpoint allows a support manager to create a new FAQ entry.
     * The ticket content must be Markdown. Basic validation is performed at the API layer to reject
     * empty content or HTML/script tags embedded in the content.
     */
    @Operation(
            summary = "Create a new faq ticket.",
            description = "This allows user with ROLE_SUPPORT_MANAGER to create a FAQ ticket. " +
                    "This FAQ tickets contains Markdown content and will be validated or rejected based on basic validation rules. " +
                    "The FAQ tickets contains information for users and also more detailed and contextual information for LLM to be used " +
                    "by the LLM to generate user free text searches.",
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
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_SUPPORT_MANAGER')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postCreateFaq(
            HttpServletRequest request,
            @RequestBody(required = true) PrivTicketCreationBody body
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            // Check context
            if ( ! body.isFaqEligible() ) throw new ITParseException("tickets-faq-invalid-context");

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
     * Get the private FAQ ticket list
     *
     * This endpoint returns the list of FAQ tickets that are public and can be display w/o being logger like on a
     * website. FAQ tickets are special tickets that are created by support manager and contains information for users
     * even not identified.
     *
     */
    @Operation(
            summary = "List the private FAQ tickets.",
            description = "This allows a identified user access the FAQ information. " +
                    "This endpoint returns the list of FAQ tickets that are private and requires to be logged in. " +
                    "FAQ tickets are special tickets that are created by support manager and contains information for users even not identified." +
                    "FAQ contains Markdown content. You can specify a page and a page size.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "FAQ entries list",
                            content = @Content(array = @ArraySchema(schema = @Schema( implementation = PrivTicketFaqResponseItf.class)))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getPublicFaq(
            HttpServletRequest request,
            @Parameter(required = false, name = "page", description = "Page number starting at 0", example = "0") @RequestParam("page") Optional<Integer> page,
            @Parameter(required = false, name = "size", description = "Page size", example = "10") @RequestParam("size") Optional<Integer> size
    ) {
        try {
            List<PrivTicketFaqResponseItf> r = ticketsService.listFaqTickets(request.getUserPrincipal().getName(), request, size.orElse(10), page.orElse(0));
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        }
    }


}
