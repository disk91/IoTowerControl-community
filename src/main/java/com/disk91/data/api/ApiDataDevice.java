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
package com.disk91.data.api;

import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.data.api.interfaces.DataDeviceValuesResponseItf;
import com.disk91.data.services.DataQueryService;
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
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag( name = "Device data", description = "Data of the devices, decoded from the received frames" )
@CrossOrigin
@RequestMapping(value = "/data/1.0/device")
@RestController
public class ApiDataDevice {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DataQueryService dataQueryService;

    /**
     * Get the values of fields of a device over a period
     *
     * The values are read in the resolution matching the length of the period: non aggregated values up to 72h (by
     * default), hourly aggregates up to 31 days, daily aggregates above; a coarser resolution can be requested.
     * Optionally grouped by timestamp.
     */
    @Operation(
            summary = "Get the values of fields of a device over a period",
            description = "Return the values of the requested fields (all the fields of the device family by default) " +
                    "between from and to (included, ms since epoch; default: the last 24 hours), each value with its " +
                    "timestamp, oldest first. The resolution is chosen from the length of the period: raw values up to " +
                    "72 hours, hourly aggregates up to 31 days, daily aggregates above (configurable); resolution=hour or " +
                    "day requests a coarser one. Aggregated values: one point per local hour / day of the device (t = " +
                    "real UTC start of the period) whose value follows the field aggregation (average with min / max, " +
                    "sum, count, increase...); compact fields return their segments (t, to), positions their simplified " +
                    "track; fields with aggregation none are flagged available=false. Periods not yet aggregated are " +
                    "computed on the fly (provisionalFromMs). " +
                    "Numeric fields are flagged display=chart, boolean, string and array fields display=list. With " +
                    "grouped=true the values are returned in rows sharing the same timestamp. HTTP 206 when the number " +
                    "of values has been limited (truncated, the oldest values are returned). Requires the device read " +
                    "role on the device (global, on a group of the device or owner of one of its groups).",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Values of the device",
                            content = @Content(schema = @Schema(implementation = DataDeviceValuesResponseItf.class))),
                    @ApiResponse(responseCode = "206", description = "Values limited to the oldest ones (truncated)",
                            content = @Content(schema = @Schema(implementation = DataDeviceValuesResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid device id, period, field names or resolution", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "No device read role on the device", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}/values",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceValues(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id,
            @Parameter(description = "Comma separated field names, all the fields of the device family when empty") @RequestParam(value = "names", required = false) String names,
            @Parameter(description = "Start of the period, included (ms since epoch), default to - 24h") @RequestParam(value = "from", required = false) Long from,
            @Parameter(description = "End of the period, included (ms since epoch), default now") @RequestParam(value = "to", required = false) Long to,
            @Parameter(description = "Group the values by timestamp (rows), default false") @RequestParam(value = "grouped", required = false, defaultValue = "false") boolean grouped,
            @Parameter(description = "Resolution: auto (default, from the length of the period), raw, hour or day; finer than the one of the period is refused") @RequestParam(value = "resolution", required = false) String resolution
    ) {
        try {
            DataDeviceValuesResponseItf r = dataQueryService.getDeviceValues(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    names,
                    from,
                    to,
                    grouped,
                    resolution,
                    request
            );
            return new ResponseEntity<>(r, ( r.isTruncated() ) ? HttpStatus.PARTIAL_CONTENT : HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        }
    }

}
