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

package com.disk91.devices.api;

import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.tools.exceptions.ITHackerException;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.devices.api.interfaces.*;
import com.disk91.devices.services.DeviceManagementService;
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

@Tag( name = "Device API", description = "Device management: list, search, detail, technical configuration, groups, deletion" )
@CrossOrigin
@RequestMapping(value = "/devices/1.0/device")
@RestController
public class ApiDevice {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DeviceManagementService deviceManagementService;

    // ================================================================================================================
    // LIST / SEARCH / GET
    // ================================================================================================================

    /**
     * Get a page of the devices of a group
     *
     * The requester needs the device read role on the group. An instance of a master device is replaced by the
     * master device, listed once. Deleted devices are hidden unless requested.
     */
    @Operation(
            summary = "Get a page of the devices of a group",
            description = "The requester needs the device read role on the group (directly, through a parent group or an ACL). " +
                    "A device having an instanceOfId is replaced by its master device, listed once. Default view: the LOST, " +
                    "TRASHED and DELETED devices are hidden (use the search to get them). Sort: name (default), lastSeen (most " +
                    "recent first), batteryLevel, firmwareVersion, order asc / desc. Each entry gives the roles of the requester on the device. Sorted by name.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Page of devices",
                            content = @Content(schema = @Schema(implementation = DeviceListResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Group not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/group/{groupId}",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getGroupDevices(
            HttpServletRequest request,
            @Parameter(description = "Group shortId", required = true) @PathVariable String groupId,
            @Parameter(description = "Page number starting at 0") @RequestParam(value = "page", required = false, defaultValue = "0") int page,
            @Parameter(description = "Page size, 0 for the default") @RequestParam(value = "size", required = false, defaultValue = "0") int size,
            @Parameter(description = "Include the sub-groups devices") @RequestParam(value = "subGroups", required = false, defaultValue = "false") boolean subGroups,
            @Parameter(description = "Sort: name (default), lastSeen, batteryLevel, firmwareVersion") @RequestParam(value = "sort", required = false) String sort,
            @Parameter(description = "Order: asc / desc, default desc for lastSeen and asc otherwise") @RequestParam(value = "order", required = false) String order
    ) {
        try {
            DeviceListResponseItf r = deviceManagementService.getGroupDevices(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    groupId,
                    page,
                    size,
                    subGroups,
                    sort,
                    order,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

    /**
     * Get the first devices names of a group
     *
     * Light list (id and name) to compose a list, sorted by name, with the total number of devices of the group.
     */
    @Operation(
            summary = "Get the first devices names of a group",
            description = "Returns the id and the name of at most max devices of the group, sorted by name, and the total " +
                    "number of devices of the group (sort and order optional, as the group list). Same content as the group list (default view): instances replaced by " +
                    "their master device, LOST, TRASHED and DELETED devices hidden, sub-groups not included. " +
                    "The requester needs the device read role on the group.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Devices names and total",
                            content = @Content(schema = @Schema(implementation = DeviceNameListResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Group not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/group/{groupId}/names",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getGroupDeviceNames(
            HttpServletRequest request,
            @Parameter(description = "Group shortId", required = true) @PathVariable String groupId,
            @Parameter(description = "Max number of devices returned (1 to devices.device.names.max.size)", required = true) @RequestParam(value = "max", required = false, defaultValue = "0") int max,
            @Parameter(description = "Sort: name (default), lastSeen, batteryLevel, firmwareVersion") @RequestParam(value = "sort", required = false) String sort,
            @Parameter(description = "Order: asc / desc, default desc for lastSeen and asc otherwise") @RequestParam(value = "order", required = false) String order
    ) {
        try {
            DeviceNameListResponseItf r = deviceManagementService.getGroupDeviceNames(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    groupId,
                    max,
                    sort,
                    order,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

    /**
     * Get the modification history of a device
     *
     * Who, when and why, the most recent first. Same rights as the device detail.
     */
    @Operation(
            summary = "Get the modification history of a device",
            description = "Returns a page of the modifications of the device, the most recent first: date, login of the " +
                    "user (or system:<source> for an automatic update) and reason. Same rights as the device detail: any " +
                    "device role on one of the device groups. The history of a deleted device stays readable.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Page of history entries",
                            content = @Content(schema = @Schema(implementation = DeviceHistoryResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}/history",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceHistory(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id,
            @Parameter(description = "Page number starting at 0") @RequestParam(value = "page", required = false, defaultValue = "0") int page,
            @Parameter(description = "Page size, 0 for the default") @RequestParam(value = "size", required = false, defaultValue = "0") int size
    ) {
        try {
            DeviceHistoryResponseItf r = deviceManagementService.getDeviceHistory(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    page,
                    size,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

    /**
     * Search devices
     *
     * Search in all the groups where the requester has a device role, or in a given group, by name, attribute,
     * identifier, state and tags.
     */
    @Operation(
            summary = "Search devices",
            description = "Search the devices of all the groups (sub-groups included) where the requester has a device role " +
                    "(READ, WRITE, ADMIN, CONFIG), or of a given group. Criteria: part of the name, attribute key / clear value, " +
                    "exact value of one of the identifiers, states, tags. Without states, the LOST, TRASHED and DELETED devices " +
                    "are hidden unless allStates is true; explicit states are searched whatever they are. " +
                    "Instances are replaced by their master device. Each entry gives the roles of the requester.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Page of devices, empty when nothing matches",
                            content = @Content(schema = @Schema(implementation = DeviceListResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Group not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/search",
            produces = "application/json",
            method = RequestMethod.POST
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postDeviceSearch(
            HttpServletRequest request,
            @RequestBody(required = false) DeviceSearchBody body
    ) {
        try {
            DeviceListResponseItf r = deviceManagementService.searchDevices(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    body,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITHackerException x) {
            return new ResponseEntity<>(ActionResult.TEAPOT(x.getMessage()), HttpStatus.I_AM_A_TEAPOT);
        }
    }

    /**
     * Get a device
     *
     * Any device role on one of the device groups, or on one of its instances, is required.
     */
    @Operation(
            summary = "Get a device",
            description = "Any device role on one of the device groups (or on one of its instances for a master device) is required. " +
                    "The device key, the billing periods and the metadata verification date are never returned. Encrypted data " +
                    "(location, attributes) are returned decrypted, hide_ / chide_ attributes are obfuscated without the WRITE role. " +
                    "Associated groups are limited to the groups of the requester.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Device detail",
                            content = @Content(schema = @Schema(implementation = DeviceResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDevice(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id
    ) {
        try {
            DeviceResponseItf r = deviceManagementService.getDevice(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

    // ================================================================================================================
    // UPDATE
    // ================================================================================================================

    /**
     * Update the technical configuration of a device
     *
     * Device admin role on one of the device groups required. Null fields are unchanged.
     */
    @Operation(
            summary = "Update the technical configuration of a device",
            description = "Device admin role on one of the device groups required. Every null field is left unchanged, lists replace " +
                    "the existing value. Not modifiable: instanceOfId, dataStreamId, states, dates, tags, battery measures, " +
                    "creation / update traces, billing periods, device key. A new family must be accessible to the requester " +
                    "(defaults are not applied again), a new billing group requires the group admin role on it, the location is " +
                    "refused when dynamic, changing dataEncrypted converts the device structure but not the stored data.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Device updated",
                            content = @Content(schema = @Schema(implementation = DeviceResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device, family or group not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putDeviceUpdate(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id,
            @RequestBody(required = true) DeviceUpdateBody body
    ) {
        try {
            DeviceResponseItf r = deviceManagementService.updateDevice(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    body,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITHackerException x) {
            return new ResponseEntity<>(ActionResult.TEAPOT(x.getMessage()), HttpStatus.I_AM_A_TEAPOT);
        }
    }

    /**
     * Generate a new public id for a device
     *
     * Device admin role required, the previous public id is revoked.
     */
    @Operation(
            summary = "Generate a new public id for a device",
            description = "Device admin role on one of the device groups required. The public id is 8 random bytes in hex, " +
                    "the previous public id is revoked.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Public id generated",
                            content = @Content(schema = @Schema(implementation = DevicePublicIdResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}/publicid",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putDevicePublicId(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id
    ) {
        try {
            DevicePublicIdResponseItf r = deviceManagementService.generatePublicId(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

    /**
     * Add / remove associated groups of a device
     *
     * Device admin role on the device and group admin / local group admin role on each group changed.
     */
    @Operation(
            summary = "Add / remove associated groups of a device",
            description = "Danger zone. Device admin role on the device and group admin or local group admin role on each group " +
                    "added or removed are required. The body lists the additions and the removals, not the full list. " +
                    "A device keeps at least one group.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Groups changed",
                            content = @Content(schema = @Schema(implementation = DeviceResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device or group not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}/groups",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putDeviceGroups(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id,
            @RequestBody(required = true) DeviceGroupsUpdateBody body
    ) {
        try {
            DeviceResponseItf r = deviceManagementService.updateDeviceGroups(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    body,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

    // ================================================================================================================
    // DELETE
    // ================================================================================================================

    /**
     * Logically delete a device
     *
     * Device admin role required. The device gets the DELETED state and is hidden from the default searches.
     */
    @Operation(
            summary = "Logically delete a device",
            description = "Danger zone. Device admin role on one of the device groups required. The device gets the DELETED state, " +
                    "it is hidden from the default searches and no more found by its communication ids; it is kept with its history.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Device deleted", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error or already deleted", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}",
            produces = "application/json",
            method = RequestMethod.DELETE
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> deleteDevice(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id
    ) {
        try {
            deviceManagementService.deleteDevice(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    request
            );
            return new ResponseEntity<>(ActionResult.OK("dev-device-deleted-ok"), HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }
}
