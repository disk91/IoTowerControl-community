/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2025.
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
package com.disk91.common.api;

import com.disk91.common.api.interfaces.ActionResult;
import com.disk91.common.services.PrivCaptchaService;
import com.disk91.common.tools.exceptions.ITHackerException;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag( name = "Captcha API public endpoints", description = "The captcha API endpoint help to secure the registration" )
@CrossOrigin
@RequestMapping(value = "/common/1.0/captcha")
@RestController
public class PrivCaptchaApi {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivCaptchaService privCaptchaService;

    /**
     * Get a PNG captcha image by its name
     *
     * Return the PNG image located in classpath resources under resources/img/{x}.png.
     * @param request - Technical request (used for IP tracing)
     * @param x - Image base name without extension
     * @return PNG binary stream
     */
    @Operation(
            summary = "Get a PNG captcha image by its name",
            description = "Return the PNG image based on it's name provided by the capchka generation endpoint.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "PNG image content", content = @Content(mediaType = "image/png")),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Not Found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Security issue", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(
            value = "/{x}/{ref}/",
            produces = "image/png",
            method = RequestMethod.GET
    )
    // ----------------------------------------------------------------------
    public ResponseEntity<?> getCaptchaByName(
            HttpServletRequest request,
            @PathVariable("x") String x,
            @PathVariable(name = "ref", required = true) String ref
    ) {
        try {
            // Extract requester if available (anonymous otherwise)
            String requester = (request.getUserPrincipal() != null) ? request.getUserPrincipal().getName() : "anonymous";

            // Delegate to service for validation and binary loading
            byte[] png = privCaptchaService.getCaptchaPng(
                    "public",
                    x,
                    ref,
                    request
            );

            // Build response with proper content type
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.IMAGE_PNG);
            // Optional: prevent content sniffing
            headers.set("X-Content-Type-Options", "nosniff");

            return new ResponseEntity<>(png, headers, HttpStatus.OK);

        } catch (ITHackerException xh) {
            // Security related issue considered as a hacking attempt
            log.warn("[console] Hacking attempt for capchka {} from IP {}", x, request.getRemoteAddr());
            return new ResponseEntity<>(ActionResult.BADREQUEST("common-captcha-error"), HttpStatus.BAD_REQUEST);
        } catch (ITNotFoundException xnf) {
            // Image not found
            log.info("[console] Capchka {} not found for requester {}", x, (request.getUserPrincipal() != null ? request.getUserPrincipal().getName() : "anonymous"));
            return new ResponseEntity<>(ActionResult.NOTFOUND("common-captcha-error"), HttpStatus.NOT_FOUND);
        } catch (ITParseException xp) {
            // Technical/IO error while reading the resource
            log.error("[console] IO error while serving capchka {} : {}", x, xp.getMessage());
            return new ResponseEntity<>(ActionResult.BADREQUEST("common-captcha-error"), HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Generate a 200x50 image made of 4 distinct 50x50 tiles (0..31) with Gaussian noise
     */
    @Operation(
            summary = "Generate captcha image (4 tiles + gaussian noise)",
            description = "Pick 4 distinct numbers in [0..31], concatenate resources/img/{n}.png (50x50) into a 200x50 image and apply gaussian noise. " +
                    "As a parameter ref, pass the validation related reference.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "PNG image content", content = @Content(mediaType = "image/png")),
                    @ApiResponse(responseCode = "400", description = "Parse Error", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "404", description = "Not Found", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "418", description = "Security issue", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @GetMapping(value = "/generate/{ref}/", produces = "image/png")
    public ResponseEntity<?> generateCaptcha(
            HttpServletRequest request,
            @PathVariable(name = "ref", required = true) String ref
    ) {
        try {
            byte[] png = privCaptchaService.generateCaptchaPng(
                    (request.getUserPrincipal() != null) ? request.getUserPrincipal().getName() : "anonymous",
                    request,
                    1.0,
                    70.0,
                    null,
                    ref
            );

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.IMAGE_PNG);
            headers.set("X-Content-Type-Options", "nosniff");
            return new ResponseEntity<>(png, headers, HttpStatus.OK);

        } catch (ITHackerException xh) {
            return new ResponseEntity<>(ActionResult.BADREQUEST("common-captcha-error"), HttpStatus.I_AM_A_TEAPOT);
        } catch (ITNotFoundException xnf) {
            return new ResponseEntity<>(ActionResult.BADREQUEST("common-captcha-error"), HttpStatus.NOT_FOUND);
        } catch (ITParseException xp) {
            return new ResponseEntity<>(ActionResult.BADREQUEST("common-captcha-error"), HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Send a part of the response (one selection)
     *
     * @param request
     * @param ref - captcha reference
     * @return
     */
    @Operation(summary = "Propose one selection for a given captcha reference",
            description = "For the captcha identified by ref, propose one selection (0..3) corresponding to the pad entry" +
                    " chosen in the 4-tile captcha image. This will be verified and 201 will bre returned on challenge success. " +
                    " 200 otherwise. It resets on every 4 calls and return 400 on reset",
            responses = {
                    @ApiResponse(responseCode = "200", description= "Response recorded", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "201", description= "Challenge completed", content = @Content(schema = @Schema(implementation = ActionResult.class))),
                    @ApiResponse(responseCode = "400", description= "Challenge Failed", content = @Content(schema = @Schema(implementation = ActionResult.class)))
            }
    )
    @RequestMapping(value="/pad/{x}/{ref}/",
            produces = MediaType.APPLICATION_JSON_VALUE,
            method= RequestMethod.GET)
    public ResponseEntity<?> requestCaptchaPad(
            HttpServletRequest request,
            @PathVariable(name="x", required = true) String x,
            @PathVariable(name = "ref", required = true) String ref
    ) {
        try {
            boolean r = privCaptchaService.submitCaptchaResponses(ref,x,request);
            if (r) {
                return new ResponseEntity<>(ActionResult.OK("common-captcha-received"), HttpStatus.CREATED);
            } else {
                return new ResponseEntity<>(ActionResult.OK("common-captcha-success"), HttpStatus.OK);
            }
        } catch (ITNotFoundException e) {
            return new ResponseEntity<>(ActionResult.BADREQUEST("common-captcha-error"), HttpStatus.BAD_REQUEST);
        }
    }
}

