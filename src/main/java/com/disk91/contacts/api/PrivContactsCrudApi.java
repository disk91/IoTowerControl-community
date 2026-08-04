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
package com.disk91.contacts.api;

import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.contacts.api.interfaces.PrivContactCreationBody;
import com.disk91.contacts.api.interfaces.PrivContactCreationResponseItf;
import com.disk91.contacts.mdb.entities.PrivContact;
import com.disk91.contacts.services.PrivContactsService;
import io.swagger.v3.oas.annotations.Operation;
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

@Tag( name = "Contacts management", description = "CRUD operation on contacts" )
@CrossOrigin
@RequestMapping(value = "/contacts/1.0/")
@RestController
public class PrivContactsCrudApi {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivContactsService contactsService;

    /**
     * This endpoint is used to create contacts.
     *
     * A contact can be created by a user with the ROLE_CONTACT_ADMIN. In that case, the user can create
     * contacts in the different groups for which they have permissions.
     * A contact can also be created by a user with the ROLE_CONTACT_WRITE. In that case, the user can only create
     * contacts associated with their virtual group, meaning those contacts are visible only to them.
     * Only the owner of a contact can modify it afterward.
     */
    @Operation(
            summary = "Create a new contact.",
            description = "This allows a connected user with the role ROLE_CONTACT_ADMIN or ROLE_CONTACT_WRITE to create a contact. " +
                    "The contact information is stored in database and accessible only to the members of the affected groups. Only ROLE_CONTACT_ADMIN can " +
                    "select groups out of the user virtual group (this one does not need to be precised in the list)",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Contact created", content = @Content(schema = @Schema(implementation = PrivContactCreationResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "",
            produces = "application/json",
            method = RequestMethod.POST
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and ( hasRole('ROLE_CONTACT_ADMIN') or hasRole('ROLE_CONTACT_WRITE') )")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postCreateContact(
            HttpServletRequest request,
            @RequestBody(required = true) PrivContactCreationBody body
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            // Delegate creation to the service
            PrivContact t = contactsService.createContact(requester, body, request);
            PrivContactCreationResponseItf r = PrivContactCreationResponseItf.of(t);
            return new ResponseEntity<>(r, HttpStatus.CREATED);
        } catch (ITParseException  | ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        } catch (Exception e) {
            log.error("[contacts] Unexpected error while creating contact: {}", e.getMessage(), e);
            return new ResponseEntity<>(ActionResult.BADREQUEST("tickets-creation-failed"), HttpStatus.BAD_REQUEST);
        }
    }


}
