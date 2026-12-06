/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
 *
 *    Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 *    and associated documentation files (the "Software"), to deal in the Software without restriction,
 *    including without limitation the rights to use, copy, modify, merge, publish, distribute,
 *    sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
 *    furnished to do so, subject to the following conditions:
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
package com.disk91.groups.api;

import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.groups.api.interfaces.GroupUpdateBody;
import com.disk91.groups.services.GroupsChangeServices;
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

@Tag( name = "Group module update API", description = "Group module update API" )
@CrossOrigin
@RequestMapping(value = "/groups/1.0/update")
@RestController
public class ApiGroupsUpdate {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected GroupsChangeServices groupsChangeServices;

    /**
     * Group update API
     *
     * Update the name, description, alert flag and default device family of a group. Null fields are not changed,
     * an empty default family removes it. The requester must be Group Admin or have the Group Local Admin right on
     * the group (or one of its parents). When the default family changes, the requester must be able to use it:
     * public family, shared family visible to the requester, or personal family owned by the requester.
     * Virtual (user) groups can't be updated.
     *
     * Private endpoint accessible to user with an active session.
     */
    @Operation(
            summary = "Group update API",
            description = "Update the name, description, alert flag and default device family of a group. Null fields are " +
                    "not changed, an empty default family removes it. The requester must be Group Admin or have the Group " +
                    "Local Admin right on the group (or one of its parents). When the default family changes, the requester " +
                    "must be able to use it: public family, shared family visible to the requester, or personal family " +
                    "owned by the requester. Virtual (user) groups can't be updated. " +
                    "Private endpoint accessible to user with an active session.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Group updated", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description = "Parse error in processing group update", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Group or default family not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{shortId}",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasAnyRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> updateGroup (
            HttpServletRequest request,
            @PathVariable String shortId,
            @RequestBody(required = true) GroupUpdateBody body
    ) {
        try {
            groupsChangeServices.updateGroup(request.getUserPrincipal().getName(), shortId, body);
            return new ResponseEntity<>(ActionResult.OK("groups-group-update-success"), HttpStatus.OK);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        }
    }

}
