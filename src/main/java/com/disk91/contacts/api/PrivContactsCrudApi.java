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
import com.disk91.contacts.api.interfaces.PrivContactDetailResponseItf;
import com.disk91.contacts.api.interfaces.PrivContactListResponseItf;
import com.disk91.contacts.api.interfaces.PrivContactUpdateBody;
import com.disk91.contacts.mdb.entities.PrivContact;
import com.disk91.contacts.services.PrivContactsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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

import java.util.ArrayList;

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


    /**
     * Update an existing contact. Only the owner can modify a contact.
     * ROLE_CONTACT_ADMIN owners can also update the group list.
     * All body fields are optional; null = no change, empty string = clear.
     */
    @Operation(
            summary = "Update an existing contact.",
            description = "Update a contact identified by its id. Only the owner can modify a contact. " +
                    "All fields are optional: null means no change, empty string clears the field. " +
                    "Only ROLE_CONTACT_ADMIN can change the group list.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Contact updated", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Contact not found", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/{contactId}",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and ( hasRole('ROLE_CONTACT_ADMIN') or hasRole('ROLE_CONTACT_WRITE') )")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putUpdateContact(
            HttpServletRequest request,
            @Parameter(description = "Contact identifier", required = true) @PathVariable String contactId,
            @RequestBody(required = true) PrivContactUpdateBody body
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            contactsService.updateContact(requester, contactId, body, request);
            return new ResponseEntity<>(ActionResult.OK("contacts-contact-updated"), HttpStatus.OK);
        } catch (ITParseException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(e.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(e.getMessage()), HttpStatus.NOT_FOUND);
        } catch (Exception e) {
            log.error("[contacts] Unexpected error while updating contact {}: {}", contactId, e.getMessage(), e);
            return new ResponseEntity<>(ActionResult.BADREQUEST("contacts-update-failed"), HttpStatus.BAD_REQUEST);
        }
    }


    /**
     * Delete a contact by its id.
     * Only the owner or a ROLE_CONTACT_ADMIN can delete a contact.
     */
    @Operation(
            summary = "Delete a contact.",
            description = "Hard-delete a contact identified by its id. " +
                    "Only the owner or a ROLE_CONTACT_ADMIN can perform this operation.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Contact deleted", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Contact not found", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/{contactId}",
            produces = "application/json",
            method = RequestMethod.DELETE
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and ( hasRole('ROLE_CONTACT_ADMIN') or hasRole('ROLE_CONTACT_WRITE') )")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> deleteContact(
            HttpServletRequest request,
            @Parameter(description = "Contact identifier", required = true) @PathVariable String contactId
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            contactsService.deleteContact(requester, contactId, request);
            return new ResponseEntity<>(ActionResult.OK("contacts-contact-deleted"), HttpStatus.OK);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(e.getMessage()), HttpStatus.NOT_FOUND);
        } catch (Exception e) {
            log.error("[contacts] Unexpected error while deleting contact {}: {}", contactId, e.getMessage(), e);
            return new ResponseEntity<>(ActionResult.BADREQUEST("contacts-delete-failed"), HttpStatus.BAD_REQUEST);
        }
    }


    /**
     * Get the full details of a contact by its id.
     * The contact must belong to at least one group the requester can access.
     */
    @Operation(
            summary = "Get full details of a contact.",
            description = "Return all decrypted fields of a contact identified by its id. " +
                    "The contact must belong to at least one group visible to the requester. " +
                    "Available to ROLE_CONTACT_USER, ROLE_CONTACT_WRITE, and ROLE_CONTACT_ADMIN.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Contact details",
                            content = @Content(schema = @Schema(implementation = PrivContactDetailResponseItf.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Contact not found or not visible", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/{contactId}",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and ( hasRole('ROLE_CONTACT_ADMIN') or hasRole('ROLE_CONTACT_WRITE') or hasRole('ROLE_CONTACT_USER') )")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getContactById(
            HttpServletRequest request,
            @Parameter(description = "Contact identifier", required = true) @PathVariable String contactId
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            PrivContactDetailResponseItf contact = contactsService.getContact(requester, contactId, request);
            return new ResponseEntity<>(contact, HttpStatus.OK);
        } catch (ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(e.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        } catch (Exception e) {
            log.error("[contacts] Unexpected error while getting contact {}: {}", contactId, e.getMessage(), e);
            return new ResponseEntity<>(ActionResult.BADREQUEST("contacts-get-failed"), HttpStatus.BAD_REQUEST);
        }
    }


    /**
     * Get the paginated list of contacts owned by the authenticated user.
     * Results are sorted by modification date descending.
     * Page size is clamped to [1, 100]; defaults to page=0, size=25.
     */
    @Operation(
            summary = "List contacts owned by the authenticated user (paginated).",
            description = "Returns a paginated list of contacts for which the requester is the owner. " +
                    "Personal data is decrypted and returned in full. " +
                    "Results are sorted by modification date descending. " +
                    "Returns 204 when no contacts exist.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Paginated list of contacts",
                            content = @Content(schema = @Schema(implementation = PrivContactListResponseItf.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and ( hasRole('ROLE_CONTACT_ADMIN') or hasRole('ROLE_CONTACT_USER') )")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getContacts(
            HttpServletRequest request,
            @Parameter(description = "Page index, 0-based", required = false) @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size, max 100", required = false) @RequestParam(defaultValue = "25") int size
    ) {
        try {
            String requester = request.getUserPrincipal().getName();
            PrivContactListResponseItf contacts = contactsService.listContacts(requester, page, size, request);
            return new ResponseEntity<>(contacts, HttpStatus.OK);
        } catch (ITNotFoundException e) {
            PrivContactListResponseItf contact = new PrivContactListResponseItf();
            contact.setTotal(0);
            contact.setPage(0);
            contact.setSize(0);
            contact.setContacts(new ArrayList<>());
            return new ResponseEntity<>(contact, HttpStatus.OK);
        } catch (ITRightException e) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(e.getMessage()), HttpStatus.FORBIDDEN);
        } catch (Exception e) {
            log.error("[contacts] Unexpected error while listing contacts: {}", e.getMessage(), e);
            return new ResponseEntity<>(ActionResult.BADREQUEST("contacts-list-failed"), HttpStatus.BAD_REQUEST);
        }
    }


}
