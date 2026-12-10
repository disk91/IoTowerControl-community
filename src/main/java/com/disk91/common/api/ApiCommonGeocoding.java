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

package com.disk91.common.api;

import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.api.interfaces.AddressGeocodingBody;
import com.disk91.common.api.interfaces.AddressGeocodingResponseItf;
import com.disk91.common.services.GoogleAddressGeocodingService;
import com.disk91.common.tools.exceptions.*;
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

@Tag( name = "Geocoding API", description = "Resolution of postal addresses into coordinates" )
@CrossOrigin
@RequestMapping(value = "/common/1.0/geocoding")
@RestController
public class ApiCommonGeocoding {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected GoogleAddressGeocodingService googleAddressGeocodingService;

    /**
     * Resolve an address into coordinates
     *
     * Based on the Google Geocoding API, results are never cached. The calls are limited per user and per instance.
     */
    @Operation(
            summary = "Resolve an address into coordinates",
            description = "Returns the candidate positions of a postal address, the best first, with the formatted address, " +
                    "the coordinates and an estimated accuracy. Based on the Google Geocoding API, the results are never cached. " +
                    "The calls are limited per user and per minute. An empty list is returned when the address is not found.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Candidate positions, empty when not found",
                            content = @Content(schema = @Schema(implementation = AddressGeocodingResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid address or geocoding failure", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Geocoding not configured", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Suspicious request", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "425", description = "Geocoding service quota reached", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "429", description = "Too many requests", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/address",
            produces = "application/json",
            method = RequestMethod.POST
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postAddressGeocoding(
            HttpServletRequest request,
            @RequestBody(required = true) AddressGeocodingBody body
    ) {
        try {
            AddressGeocodingResponseItf r = googleAddressGeocodingService.geocodeAddress(
                    request.getUserPrincipal().getName(),
                    body,
                    request
            );
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITHackerException x) {
            return new ResponseEntity<>(ActionResult.TEAPOT(x.getMessage()), HttpStatus.I_AM_A_TEAPOT);
        } catch (ITOverQuotaException x) {
            return new ResponseEntity<>(ActionResult.TOO_EARLY(x.getMessage()), HttpStatus.TOO_EARLY);
        } catch (ITTooManyException x) {
            return new ResponseEntity<>(ActionResult.TOO_MANY_REQUESTS(x.getMessage()), HttpStatus.TOO_MANY_REQUESTS);
        }
    }
}
