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
import com.disk91.data.api.interfaces.DataAggregationJobResponseItf;
import com.disk91.data.api.interfaces.DataAggregationReplayBody;
import com.disk91.data.api.interfaces.DataAggregationRecalculateResponseItf;
import com.disk91.data.api.interfaces.DataAggregationRecalculateBody;
import com.disk91.data.api.interfaces.DataAggregationStatusResponseItf;
import com.disk91.data.api.interfaces.DataAggregationTypeStatusResponseItf;
import com.disk91.data.services.DataAggregationStatusService;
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

@Tag( name = "Data aggregation", description = "Supervision of the aggregation jobs: state, history, replay" )
@CrossOrigin
@RequestMapping(value = "/data/1.0/aggregation")
@RestController
public class ApiDataAggregation {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected DataAggregationStatusService dataAggregationStatusService;

    /**
     * Get the state of the aggregations
     *
     * Overall state (ok flag for a quick display), running jobs and, per job type (period, collection), the position,
     * the expected position, the delay and the last jobs.
     */
    @Operation(
            summary = "Get the state of the aggregations",
            description = "Return the overall state of the aggregations (ok, late, failing, idle, disabled) with a simple ok " +
                    "flag for a quick display, the jobs running on all the instances and, for each job type (hour / day and " +
                    "collection), the position (start of the last aggregated period), the expected position (last period " +
                    "ready), the delay, the last jobs and the instance handling it. Only god admin, API sessions not allowed.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "State of the aggregations",
                            content = @Content(schema = @Schema(implementation = DataAggregationStatusResponseItf.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/status",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_GOD_ADMIN') and !hasRole('ROLE_LOGIN_API')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getAggregationStatus(
            HttpServletRequest request
    ) {
        try {
            return new ResponseEntity<>(dataAggregationStatusService.getStatus(request.getUserPrincipal().getName()), HttpStatus.OK);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Get the history of the aggregation jobs
     *
     * Jobs most recent first, filtered by period, collection, status and start time.
     */
    @Operation(
            summary = "Get the history of the aggregation jobs",
            description = "Return the aggregation jobs, most recent first, optionally filtered by period (hour, day), " +
                    "collection (data_raw_calc...), status (pending, running, success, failed, aborted) and start time. The history " +
                    "is kept data.aggr.history.days days. Only god admin, API sessions not allowed.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Aggregation jobs",
                            content = @Content(array = @ArraySchema(schema = @Schema(implementation = DataAggregationJobResponseItf.class)))),
                    @ApiResponse(responseCode = "400", description = "Invalid filter", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/jobs",
            produces = "application/json",
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_GOD_ADMIN') and !hasRole('ROLE_LOGIN_API')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getAggregationJobs(
            HttpServletRequest request,
            @Parameter(description = "Period type: hour or day") @RequestParam(value = "period", required = false) String period,
            @Parameter(description = "Collection name (data_raw_calc...)") @RequestParam(value = "collection", required = false) String collection,
            @Parameter(description = "Status: pending, running, success, failed, aborted") @RequestParam(value = "status", required = false) String status,
            @Parameter(description = "Jobs started from (ms since epoch)") @RequestParam(value = "from", required = false) Long from,
            @Parameter(description = "Jobs started until (ms since epoch)") @RequestParam(value = "to", required = false) Long to,
            @Parameter(description = "Maximum number of jobs, default 100, max 1000") @RequestParam(value = "limit", required = false) Integer limit
    ) {
        try {
            List<DataAggregationJobResponseItf> r = dataAggregationStatusService.getJobs(request.getUserPrincipal().getName(), period, collection, status, from, to, limit);
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Replay the aggregation of a collection from a period
     *
     * The position is moved before the period, the scheduler aggregates the periods again after removing their results.
     */
    @Operation(
            summary = "Replay the aggregation of a collection from a period",
            description = "Move the position of the job type (period, collection) before the given period: the scheduler " +
                    "aggregates again all the periods from it up to now, the previous results of each period are removed " +
                    "first. Replaying hours also replays the days containing them. The date must be at or before the current " +
                    "position. Same effect as updating the position in the parameters table. Audited. Only god admin, API sessions not allowed.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Replay registered, status of the job type",
                            content = @Content(schema = @Schema(implementation = DataAggregationTypeStatusResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid period, collection or date", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Job type not started", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/replay",
            produces = "application/json",
            method = RequestMethod.PUT
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_GOD_ADMIN') and !hasRole('ROLE_LOGIN_API')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> putAggregationReplay(
            HttpServletRequest request,
            @RequestBody(required = true) DataAggregationReplayBody body
    ) {
        try {
            DataAggregationTypeStatusResponseItf r = dataAggregationStatusService.replay(request.getUserPrincipal().getName(), body, request);
            return new ResponseEntity<>(r, HttpStatus.OK);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Recalculate the aggregation of a job type over a range
     *
     * The periods already aggregated of the range are queued and aggregated again asynchronously, the position is
     * not changed. Refused when the non aggregated values of the range are no longer available.
     */
    @Operation(
            summary = "Recalculate the aggregation of a job type over a range",
            description = "Queue the periods [fromMs, toMs[ (rounded to the period, aggregation time) of a job type (period, " +
                    "collection) for a recalculation: each period has its previous results removed and is aggregated again " +
                    "from the non aggregated values, asynchronously, by the instance handling the job type. The position is " +
                    "not changed, only the periods already aggregated are recalculated (the following ones are done by the " +
                    "scheduler). Hourly recalculation also recalculates the days already aggregated containing the hours. For " +
                    "an aggregator using the previous period (counter), the period following the range is recalculated too. " +
                    "Accepted only when the non aggregated values of the range are still kept (retention) and exist. At most " +
                    "data.aggr.recalc.max.days days. The waiting jobs are visible in the history (status pending). Audited. " +
                    "Only god admin, API sessions not allowed.",
            responses = {
                    @ApiResponse(responseCode = "202", description = "Recalculation accepted, periods queued",
                            content = @Content(schema = @Schema(implementation = DataAggregationRecalculateResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid period, collection or range, range too large or not yet aggregated, aggregations disabled or no aggregator",
                            content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "Forbidden", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Non aggregated values of the range expired or missing", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/recalculate",
            produces = "application/json",
            method = RequestMethod.POST
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE') and hasRole('ROLE_GOD_ADMIN') and !hasRole('ROLE_LOGIN_API')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> postAggregationRecalculate(
            HttpServletRequest request,
            @RequestBody(required = true) DataAggregationRecalculateBody body
    ) {
        try {
            DataAggregationRecalculateResponseItf r = dataAggregationStatusService.recalculate(request.getUserPrincipal().getName(), body, request);
            return new ResponseEntity<>(r, HttpStatus.ACCEPTED);
        } catch (ITParseException x) {
            return new ResponseEntity<>(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITNotFoundException x) {
            return new ResponseEntity<>(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITRightException x) {
            return new ResponseEntity<>(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        }
    }
}
