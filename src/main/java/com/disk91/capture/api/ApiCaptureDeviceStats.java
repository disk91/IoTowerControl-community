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
package com.disk91.capture.api;

import com.disk91.capture.api.interfaces.CaptureDeviceStatsResponseItf;
import com.disk91.capture.api.interfaces.CaptureLiveFrameResponseItf;
import com.disk91.capture.services.CaptureDeviceLiveService;
import com.disk91.capture.services.CaptureDeviceStatsService;
import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.common.tools.exceptions.ITTooManyException;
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
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Tag( name = "Capture device statistics", description = "Statistics and real time frames of a device" )
@CrossOrigin
@RequestMapping(value = "/capture/1.0/stats/device")
@RestController
public class ApiCaptureDeviceStats {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected CaptureDeviceStatsService captureDeviceStatsService;

    @Autowired
    protected CaptureDeviceLiveService captureDeviceLiveService;

    /**
     * Get the statistics of a device over the last hours
     *
     * Frames received and lost per hour, radio quality (best RSSI, best SNR, stations, noise floor) per period of
     * 10 minutes, over the last 24 hours by default. Cached and updated at most every 5 minutes.
     */
    @Operation(
            summary = "Get the statistics of a device over the last hours",
            description = "Frames received and lost per hour, radio quality per period (best RSSI, best SNR, min / max / " +
                    "average number of stations, theoretical noise floor), over the last 24 hours by default with 10 " +
                    "minutes periods. The statistics are cached and updated at most every 5 minutes (computedAtMs, " +
                    "nextRefreshMs). Requires a device role (at least read) on the device, decided by the users module.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Device statistics",
                            content = @Content(schema = @Schema(implementation = CaptureDeviceStatsResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid device id", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "No access to the device", content = @Content(schema = @Schema(implementation = ActionResult.class))),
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
    public ResponseEntity<?> getDeviceStats(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id
    ) {
        try {
            CaptureDeviceStatsResponseItf r = captureDeviceStatsService.getDeviceStats(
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
     * Real time frames of a device (Server Sent Events)
     *
     * Stream of the frames of a device as they are stored: "open" event, the last frames, then each new frame and a
     * keep alive "ping". Closed by the server after the maximum duration (30 minutes by default), the client reconnects.
     */
    @Operation(
            summary = "Real time frames of a device (Server Sent Events)",
            description = "Stream (text/event-stream) of the frames of a device as they are stored. Events: 'open' " +
                    "{ deviceId, pollMs, expiresMs }, then 'frame' (CaptureLiveFrameResponseItf, the event id is the frame id) " +
                    "for the last stored frames and for each new frame, 'ping' { timeMs } to keep the connection alive. " +
                    "The frames are read from the database every 5 seconds by default, the asynchronous storage can delay " +
                    "them. The server closes the stream after 30 minutes by default, the client reconnects. Limited number " +
                    "of streams per user. Requires a device role (at least read) on the device. The errors are returned in JSON " +
                    "before the stream opens: send 'Accept: text/event-stream, application/json'.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Event stream, frame events",
                            content = @Content(mediaType = "text/event-stream", schema = @Schema(implementation = CaptureLiveFrameResponseItf.class))),
                    @ApiResponse(responseCode = "400", description = "Invalid device id", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "403", description = "No access to the device", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Device not found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "429", description = "Too many open streams", content = @Content(schema = @Schema(implementation = ActionResult.class))),
            }
    )
    @RequestMapping(
            value = "/{id}/live",
            produces = { MediaType.TEXT_EVENT_STREAM_VALUE, MediaType.APPLICATION_JSON_VALUE },
            method = RequestMethod.GET
    )
    @PreAuthorize("hasRole('ROLE_LOGIN_COMPLETE')")
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getDeviceLive(
            HttpServletRequest request,
            @Parameter(description = "Device id", required = true) @PathVariable String id
    ) {
        try {
            SseEmitter e = captureDeviceLiveService.openDeviceLive(
                    request.getUserPrincipal().getName(),
                    request.isUserInRole("ROLE_GOD_ADMIN"),
                    id,
                    request
            );
            // No proxy buffering (nginx) nor caching of the stream
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_EVENT_STREAM)
                    .cacheControl(CacheControl.noCache())
                    .header("X-Accel-Buffering", "no")
                    .body(e);
        } catch (ITParseException x) {
            return error(ActionResult.BADREQUEST(x.getMessage()), HttpStatus.BAD_REQUEST);
        } catch (ITRightException x) {
            return error(ActionResult.FORBIDDEN(x.getMessage()), HttpStatus.FORBIDDEN);
        } catch (ITNotFoundException x) {
            return error(ActionResult.NOTFOUND(x.getMessage()), HttpStatus.NOT_FOUND);
        } catch (ITTooManyException x) {
            return error(ActionResult.TOO_MANY_REQUESTS(x.getMessage()), HttpStatus.TOO_MANY_REQUESTS);
        }
    }

    // The errors of the stream endpoint are always JSON, whatever the Accept header
    protected ResponseEntity<?> error(ActionResult r, HttpStatus s) {
        return ResponseEntity.status(s).contentType(MediaType.APPLICATION_JSON).body(r);
    }

}
