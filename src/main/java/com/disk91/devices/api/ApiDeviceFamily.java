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
import com.disk91.devices.interfaces.DeviceFamilyFilter;
import com.disk91.devices.services.DeviceFamilyService;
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

@Tag( name = "Device family API", description = "Device family management: creation, modification, deletion, search" )
@CrossOrigin
@RequestMapping(value = "/devices/1.0/family")
@RestController
public class ApiDeviceFamily {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DeviceFamilyService deviceFamilyService;

    // ================================================================================================================
    // CREATE
    // ================================================================================================================

    /**
     * Create a device family
     *
     * A Device Admin can create personal device families. A Group Admin can create device families shared with
     * groups they own or on which they have the Device Admin / Group Admin role. A God Admin can create public
     * device families. The requester becomes the owner of the family.
     */
    @Operation(
            summary = "Create a device family",
            description = "A Device Admin can create 'personal' device families. A Group Admin can create 'shared' device families " +
                    "associated with groups they own or on which they have the Device Admin / Group Admin role. " +
                    "A God Admin can create 'public' device families. The requester becomes the owner of the family. " +
                    "Hierarchy and tags are free-form and normalized to lower case.",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Device family created",
                            content = @Content(schema = @Schema(implementation = DeviceFamilyResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "",
            produces = "application/json",
            method = RequestMethod.POST
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasAnyRole('ROLE_DEVICE_ADMIN','ROLE_GOD_ADMIN')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postDeviceFamilyCreate(
            HttpServletRequest request,
            @RequestBody(required = true) DeviceFamilyCreateBody body
    ) {
        try {
            DeviceFamilyResponseItf r = deviceFamilyService.createFamily(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    request.isUserInRole("ROLE_GROUP_ADMIN"),
                    body,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.CREATED);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITHackerException x) {
            return new ResponseEntity<>(ActionResult.TEAPOT(x.getMessage()), HttpStatus.I_AM_A_TEAPOT);
        }
    }

    // ================================================================================================================
    // UPDATE
    // ================================================================================================================

    /**
     * Update a device family
     *
     * Only the owner or a God Admin can modify a device family. Every null field is left unchanged. The id and
     * the structure version can't be modified. Changing the scope or adding groups requires the same rights as creation.
     */
    @Operation(
            summary = "Update a device family",
            description = "Only the owner or a God Admin can modify a device family. Every null field of the body is left unchanged, " +
                    "lists and objects fully replace the existing value. The id and the structure version can't be modified. " +
                    "Changing the scope or adding sharing groups requires the same rights as the creation.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Device family updated",
                            content = @Content(schema = @Schema(implementation = DeviceFamilyResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error or concurrent modification", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device family not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasAnyRole('ROLE_DEVICE_ADMIN','ROLE_GOD_ADMIN')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putDeviceFamilyUpdate(
            HttpServletRequest request,
            @Parameter(description = "Device family id", required = true) @PathVariable String id,
            @RequestBody(required = true) DeviceFamilyUpdateBody body
    ) {
        try {
            DeviceFamilyResponseItf r = deviceFamilyService.updateFamily(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    request.isUserInRole("ROLE_GROUP_ADMIN"),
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

    // ================================================================================================================
    // DELETE
    // ================================================================================================================

    /**
     * Delete a device family
     *
     * Only the owner or a God Admin can delete a device family. A device family used by devices can't be deleted.
     */
    @Operation(
            summary = "Delete a device family",
            description = "Only the owner or a God Admin can delete a device family. A device family still used by devices can't be deleted.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Device family deleted", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error, family in use or concurrent modification", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device family not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}",
            produces = "application/json",
            method = RequestMethod.DELETE
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasAnyRole('ROLE_DEVICE_ADMIN','ROLE_GOD_ADMIN')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> deleteDeviceFamily(
            HttpServletRequest request,
            @Parameter(description = "Device family id", required = true) @PathVariable String id
    ) {
        try {
            deviceFamilyService.deleteFamily(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    request
            );
            return new ResponseEntity<>(ActionResult.OK("dev-family-deleted"), HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

    // ================================================================================================================
    // READ
    // ================================================================================================================

    /**
     * Get a device family
     *
     * Return the full description of a device family accessible to the requester: public, owned, or shared with
     * one of the requester groups (or a parent group).
     */
    @Operation(
            summary = "Get a device family",
            description = "Return the full description of a device family accessible to the requester: public, owned, " +
                    "or shared with one of the requester groups (or a parent group). God Admin can access all the families.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Device family",
                            content = @Content(schema = @Schema(implementation = DeviceFamilyResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device family not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamily(
            HttpServletRequest request,
            @Parameter(description = "Device family id", required = true) @PathVariable String id
    ) {
        try {
            DeviceFamilyResponseItf r = deviceFamilyService.getFamily(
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
     * Search the accessible device families
     *
     * Search the device families accessible to the requester using the hierarchy (vendor, type, model, version),
     * tags, name and scope. Every empty criterion is ignored. Result is paginated and sorted by name.
     */
    @Operation(
            summary = "Search the accessible device families",
            description = "Search the device families accessible to the requester using any subset of vendor, type, model, version, " +
                    "tags (all required), name (contains) and scope. Every empty criterion is ignored, so an empty body lists all " +
                    "the accessible families. Result is paginated and sorted by name.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Matching device families",
                            content = @Content(schema = @Schema(implementation = DeviceFamilyListResponseItf.class))),
                    @ApiResponse(responseCode = "204", description = "No device family matches the search"),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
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
    public ResponseEntity<?> postDeviceFamilySearch(
            HttpServletRequest request,
            @RequestBody(required = false) DeviceFamilySearchBody body
    ) {
        try {
            DeviceFamilyListResponseItf r = deviceFamilyService.searchFamilies(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    body,
                    request
            );
            if ( r.getTotal() == 0 ) return new ResponseEntity<>(HttpStatus.NO_CONTENT);
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITHackerException x) {
            return new ResponseEntity<>(ActionResult.TEAPOT(x.getMessage()), HttpStatus.I_AM_A_TEAPOT);
        }
    }

    // ================================================================================================================
    // HIERARCHY
    // ================================================================================================================

    /**
     * Common processing of the hierarchy list endpoints
     * @param request - the request
     * @param level - hierarchy level to list
     * @param vendor - optional vendor restriction
     * @param type - optional type restriction
     * @param model - optional model restriction
     * @return the response entity
     */
    protected ResponseEntity<?> getHierarchyLevel(
            HttpServletRequest request,
            DeviceFamilyFilter.HierarchyLevel level,
            String vendor,
            String type,
            String model
    ) {
        try {
            List<String> r = deviceFamilyService.getHierarchyValues(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    level,
                    vendor,
                    type,
                    model,
                    request
            );
            if ( r.isEmpty() ) return new ResponseEntity<>(HttpStatus.NO_CONTENT);
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITHackerException x) {
            return new ResponseEntity<>(ActionResult.TEAPOT(x.getMessage()), HttpStatus.I_AM_A_TEAPOT);
        }
    }

    /**
     * List the vendors of the accessible device families
     */
    @Operation(
            summary = "List the vendors of the accessible device families",
            description = "Return the sorted list of distinct vendors over the device families accessible to the requester.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "List of vendors",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class)))),
                    @ApiResponse(responseCode = "204", description = "No vendor available"),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/hierarchy/vendors",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamilyVendors(
            HttpServletRequest request
    ) {
        return getHierarchyLevel(request, DeviceFamilyFilter.HierarchyLevel.VENDOR, null, null, null);
    }

    /**
     * List the types of the accessible device families, optionally for a given vendor
     */
    @Operation(
            summary = "List the types of the accessible device families",
            description = "Return the sorted list of distinct sensor types over the device families accessible to the requester, " +
                    "optionally restricted to a vendor.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "List of types",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class)))),
                    @ApiResponse(responseCode = "204", description = "No type available"),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/hierarchy/types",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamilyTypes(
            HttpServletRequest request,
            @Parameter(description = "Vendor restriction") @RequestParam(value = "vendor", required = false) String vendor
    ) {
        return getHierarchyLevel(request, DeviceFamilyFilter.HierarchyLevel.TYPE, vendor, null, null);
    }

    /**
     * List the models of the accessible device families, optionally for a given vendor / type
     */
    @Operation(
            summary = "List the models of the accessible device families",
            description = "Return the sorted list of distinct models over the device families accessible to the requester, " +
                    "optionally restricted to a vendor and / or a type.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "List of models",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class)))),
                    @ApiResponse(responseCode = "204", description = "No model available"),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/hierarchy/models",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamilyModels(
            HttpServletRequest request,
            @Parameter(description = "Vendor restriction") @RequestParam(value = "vendor", required = false) String vendor,
            @Parameter(description = "Type restriction") @RequestParam(value = "type", required = false) String type
    ) {
        return getHierarchyLevel(request, DeviceFamilyFilter.HierarchyLevel.MODEL, vendor, type, null);
    }

    /**
     * List the versions of the accessible device families, optionally for a given vendor / type / model
     */
    @Operation(
            summary = "List the versions of the accessible device families",
            description = "Return the sorted list of distinct versions over the device families accessible to the requester, " +
                    "optionally restricted to a vendor, a type and / or a model.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "List of versions",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class)))),
                    @ApiResponse(responseCode = "204", description = "No version available"),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/hierarchy/versions",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamilyVersions(
            HttpServletRequest request,
            @Parameter(description = "Vendor restriction") @RequestParam(value = "vendor", required = false) String vendor,
            @Parameter(description = "Type restriction") @RequestParam(value = "type", required = false) String type,
            @Parameter(description = "Model restriction") @RequestParam(value = "model", required = false) String model
    ) {
        return getHierarchyLevel(request, DeviceFamilyFilter.HierarchyLevel.VERSION, vendor, type, model);
    }

    /**
     * List the tags of the accessible device families, to help the search
     */
    @Operation(
            summary = "List the tags of the accessible device families",
            description = "Return the sorted list of distinct tags over the device families accessible to the requester " +
                    "(public, owned, shared with one of its groups or sub-groups). Optionally restricted to the tags " +
                    "starting with a prefix (autocompletion) and to a vendor / type / model. The list size is limited " +
                    "by configuration.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "List of tags",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = String.class)))),
                    @ApiResponse(responseCode = "204", description = "No tag available"),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/tags",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamilyTags(
            HttpServletRequest request,
            @Parameter(description = "Tag prefix") @RequestParam(value = "prefix", required = false) String prefix,
            @Parameter(description = "Vendor restriction") @RequestParam(value = "vendor", required = false) String vendor,
            @Parameter(description = "Type restriction") @RequestParam(value = "type", required = false) String type,
            @Parameter(description = "Model restriction") @RequestParam(value = "model", required = false) String model
    ) {
        try {
            List<String> r = deviceFamilyService.getTags(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    prefix,
                    vendor,
                    type,
                    model,
                    request
            );
            if ( r.isEmpty() ) return new ResponseEntity<>(HttpStatus.NO_CONTENT);
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITHackerException x) {
            return new ResponseEntity<>(ActionResult.TEAPOT(x.getMessage()), HttpStatus.I_AM_A_TEAPOT);
        }
    }

    // ================================================================================================================
    // CATALOGS
    // ================================================================================================================

    /**
     * List the units usable in a device family data field, grouped by category
     *
     * Each unit provides its value (as expected in the data field 'unit'), the i18n key of its name (slug) and the
     * i18n key of its detailed description (note-detail). An optional category restricts the result to one category.
     */
    @Operation(
            summary = "List the units usable in a device family data field, grouped by category",
            description = "Each unit provides its value (as expected in the data field 'unit'), the i18n key of its name ('slug') " +
                    "and the i18n key of its detailed description ('note-detail'). Each category provides its identifier and " +
                    "the i18n key of its name. The optional 'category' parameter restricts the result to one category.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Units grouped by category",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = DeviceFamilyUnitCategoryResponseItf.class)))),
                    @ApiResponse(responseCode = "400", description = "Unknown category", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/units",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamilyUnits(
            HttpServletRequest request,
            @Parameter(description = "Category restriction, like 'temperature'") @RequestParam(value = "category", required = false) String category
    ) {
        try {
            List<DeviceFamilyUnitCategoryResponseItf> r = deviceFamilyService.getUnitCatalog(category);
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * List the aggregation types usable in a device family data field
     *
     * Each aggregation provides its value (as expected in the data field 'aggregation'), the i18n key of its name
     * (slug), the i18n key of its detailed description (note-detail) and its usage constraints.
     */
    @Operation(
            summary = "List the aggregation types usable in a device family data field",
            description = "Each aggregation provides its value (as expected in the data field 'aggregation'), the i18n key of " +
                    "its name ('slug'), the i18n key of its detailed description ('note-detail'), and whether it requires a " +
                    "numeric field ('numericOnly') or can be applied on an array field ('arrayCompatible').",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Aggregation types",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = DeviceFamilyAggregationResponseItf.class)))),
            }
    )
    @RequestMapping(
            value = "/aggregations",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceFamilyAggregations(
            HttpServletRequest request
    ) {
        return new ResponseEntity<>(deviceFamilyService.getAggregationCatalog(), HttpStatus.OK);
    }

}
