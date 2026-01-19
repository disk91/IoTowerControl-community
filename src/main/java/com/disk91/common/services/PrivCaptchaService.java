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
package com.disk91.common.services;

import com.disk91.common.tools.Now;
import com.disk91.common.tools.RandomString;
import com.disk91.common.tools.Tools;
import com.disk91.common.tools.exceptions.ITHackerException;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITParseException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
public class PrivCaptchaService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    private static final int FILE_SZ = 6;

    /**
     * In-memory representation of a captcha
     * -
     * Captcha are stored temporarily in memory until they are solved.
     * This service is not currently distributed — it would require affinity; this should be reviewed later (@TODO)
     * If the application restarts, the in-progress captcha will be lost but the impact remains very limited.
     * -
     * The mechanism is based on composing a dynamic image made of 4 symbols chosen from 32 possible symbols.
     * These symbols are noised to prevent OCR attacks. The challenge is to find the symbols (in no particular order)
     * on a keypad representing 16 of the 32 possible symbols, including the 4 searched for, in a random order.
     * These keypad symbols are also dynamically noised to avoid signature-based attacks.
     */
    protected class InMemoryCaptcha {
        public String ref;
        public int [] pad; // 16 values for the pad
        public int [] value; // 4 values for the captcha
        public int [] responses; // 4 responses provided
        protected int trials;
        protected boolean validated;
        protected long creationDate;
        protected long [] responsesDate; // TS of the first element proposed
        protected int response; // rolling response state
        protected String[] imgPadName; // Ramdom name for each pad image

        public InMemoryCaptcha(String ref) {
            this.ref = ref;
            this.pad = new int[16];
            this.value = new int[4];
            this.responses = new int[4];
            this.responsesDate = new long[4];
            this.trials = 0;
            this.validated = false;
            this.creationDate = Now.NowUtcMs();
            this.response = 0;
            this.imgPadName = new String[16];
            for ( int i = 0 ; i < 16 ; i++ ) {
                this.imgPadName[i] = RandomString.getRandomAZString(FILE_SZ);
            }
        }

        // Return true if the response is accepted ( even if the response is wrong but the sequence not completed )
        synchronized public boolean addResponse(int v) {
            if ( trials > 2 ) {
                // Already validated 3 times
                return false;
            }
            // Not the last response on the 4th
            if ( response < 3 ) {
                this.responses[response] = v;
                this.responsesDate[response] = Now.NowUtcMs();
                this.response++;
                return true;
            } else {
                // Last response
                this.responses[response] = v;
                this.responsesDate[response] = Now.NowUtcMs();

                // Verification
                boolean allOk = true;
                for ( int i = 0 ; i < 4 ; i++ ) {
                    if (this.value[i] != this.responses[i]) {
                        allOk = false;
                        break;
                    }
                }
                this.validated = allOk;

                // reset response for next try
                this.trials++;
                this.response = 0;
                this.responses = new int[4]; // clear responses
                return allOk;
            }
        }

        public boolean isToTrash() {
            // too old
            return ( ( Now.NowUtcMs() - this.creationDate ) > Now.ONE_MINUTE * 10 );
        }

        // this is more for the test to simplify validation
        public void forceValidation() {
            this.validated = true;
        }

    }

    // Store the currently used captcha in memory
    protected final HashMap<String, InMemoryCaptcha> captchaStore = new HashMap<>();

    @Scheduled(initialDelay = 600_000, fixedDelay = 60_000)
    public void cleanupOldCaptchas() {
        synchronized ( this.captchaStore ) {
            ArrayList<String> toRemove = new ArrayList<>();
            for ( InMemoryCaptcha imc : this.captchaStore.values() ) {
                if ( imc.isToTrash() ) {
                    toRemove.add(imc.ref);
                }
            }
            for ( String s : toRemove ) {
                this.captchaStore.remove(s);
            }
        }
    }

    // --------------------------------------------------------
    // Generate the 4 images PNG file
    // --------------------------------------------------------

    private static final int TILE_W = 50;
    private static final int TILE_H = 50;
    private static final int CANVAS_W = TILE_W * 4;
    private static final int CANVAS_H = TILE_H;

    /**
     * Service - Generate a PNG captcha 200x50 made of 4 distinct 50x50 tiles (0..31) with gaussian noise
     * @param requester - Who is requesting (for logs)
     * @param req - HttpServletRequest for IP tracing
     * @param density - noise density [0..1]
     * @param sigma - gaussian std-dev >= 0
     * @param seed - optional RNG seed
     * @param ref - reference used, as an example the signup validation key
     * @return PNG bytes
     * @throws ITHackerException - if an attack pattern is detected
     * @throws ITNotFoundException - if a tile resource is missing/unreadable
     * @throws ITParseException - if inputs are invalid or technical IO error occurs
     */
    public byte[] generateCaptchaPng(
            String requester,
            HttpServletRequest req,
            Double density,
            Double sigma,
            Long seed,
            String ref
    ) throws ITHackerException, ITNotFoundException, ITParseException {

        // ---- Validate inputs (Parse errors) ----
        if (density == null || density < 0.0 || density > 1.0) {
            throw new ITParseException("common-captcha-invalid-density");
        }
        if (sigma == null || sigma < 0.0) {
            throw new ITParseException("common-captcha-invalid-sigma");
        }

        // -- when seed is null, get seed from the ref
        if ( seed == null ) {
            byte[] refBytes = ref.getBytes(StandardCharsets.UTF_8);
            seed = 0L;
            for ( byte b : refBytes ) seed += b;
        }

        // ---- RNG and 4 distinct indices in [0..31] ----
        final Random rnd = (seed == null) ? new Random() : new Random(seed);
        List<Integer> pool = IntStream.range(0, 32).boxed().collect(Collectors.toList());
        Collections.shuffle(pool, rnd);
        int[] idx = new int[] { pool.get(0), pool.get(1), pool.get(2), pool.get(3) };


        // Create the captcha in memory store
        InMemoryCaptcha imc = new InMemoryCaptcha(ref);
        System.arraycopy(idx, 0, imc.value, 0, 4);

        // Build a pad of 16 distinct indices (includes the 4 chosen) and shuffle it
        List<Integer> padList = new ArrayList<>();
        for (int i = 0; i < 16; i++) padList.add(pool.get(i));
        Collections.shuffle(padList, rnd);
        int[] pad = padList.stream().mapToInt(Integer::intValue).toArray();
        System.arraycopy(pad, 0, imc.pad, 0, 16);

        // Save in memory store
        synchronized ( this.captchaStore ) {
            this.captchaStore.put(ref, imc);
        }

        try {
            // ---- Load 4 tiles 50x50 from classpath resources/img/captcha/{n}.png ----
            BufferedImage[] tiles = new BufferedImage[4];
            for (int i = 0; i < 4; i++) {
                String path = "img/captcha/" + idx[i] + ".png";
                ClassPathResource res = new ClassPathResource(path);
                if (!res.exists()) {
                    throw new ITNotFoundException("common-captcha-tile-missing");
                }
                try (InputStream is = res.getInputStream()) {
                    BufferedImage img = ImageIO.read(is);
                    if (img == null) throw new ITNotFoundException("common-captcha-tile-unreadable");
                    if (img.getWidth() != TILE_W || img.getHeight() != TILE_H) {
                        BufferedImage scaled = new BufferedImage(TILE_W, TILE_H, BufferedImage.TYPE_INT_ARGB);
                        Graphics2D g = scaled.createGraphics();
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g.drawImage(img, 0, 0, TILE_W, TILE_H, null);
                        g.dispose();
                        img = scaled;
                    }
                    tiles[i] = img;
                } catch (IOException ioe) {
                    throw new ITParseException("common-captcha-io-error");
                }
            }

            // ---- Compose 200x50 ----
            BufferedImage canvas = new BufferedImage(CANVAS_W, CANVAS_H, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2d = canvas.createGraphics();
            for (int i = 0; i < 4; i++) {
                g2d.drawImage(tiles[i], i * TILE_W, 0, null);
            }
            g2d.dispose();

            // ---- Apply gaussian noise (density probability per pixel) ----
            applyGaussianNoise(canvas, density, sigma, rnd);

            // ---- Encode PNG ----
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(canvas, "png", baos);
            return baos.toByteArray();

        } catch (ITNotFoundException | ITParseException e) {
            throw e;
        } catch (Exception e) {
            // Any unexpected technical failure
            throw new ITParseException("captcha-unexpected-error");
        }
    }

    /**
     * Apply per-pixel gaussian noise with probability 'density'
     */
    private static void applyGaussianNoise(BufferedImage img, double density, double sigma, Random rnd) {
        final int w = img.getWidth();
        final int h = img.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (rnd.nextDouble() <= density) {
                    int argb = img.getRGB(x, y);
                    int a = (argb >>> 24) & 0xFF;
                    int r = (argb >>> 16) & 0xFF;
                    int g = (argb >>>  8) & 0xFF;
                    int b = (argb       ) & 0xFF;

                    int nr = clamp(r + (int)Math.round(rnd.nextGaussian() * sigma));
                    int ng = clamp(g + (int)Math.round(rnd.nextGaussian() * sigma));
                    int nb = clamp(b + (int)Math.round(rnd.nextGaussian() * sigma));

                    img.setRGB(x, y, (a << 24) | (nr << 16) | (ng << 8) | nb);
                }
            }
        }
    }

    private static int clamp(int v) { return (v < 0) ? 0 : (Math.min(v, 255)); }


    private static final double DEF_DENSITY = 0.3; // noise density for served captcha images
    private static final double DEF_SIGMA = 30.0; // noise sigma for served captcha images

    /**
     * Service - Load a PNG captcha from classpath
     * @param requester - Who is requesting the image (for logs)
     * @param x - Image base name without extension value 1 to 16
     * @param req - Technical request to extract IP for security logs
     * @return PNG binary content
     * @throws ITHackerException - When the name is invalid or looks like an attack
     * @throws ITNotFoundException - When the image does not exist
     * @throws ITParseException - When an IO error occurs while reading the image
     */
    public byte[] getCaptchaPng(
            String requester,
            String x,
            String ref,
            HttpServletRequest req
    ) throws ITHackerException, ITNotFoundException, ITParseException {

        // Validate input: only allow safe characters to prevent path traversal
        if (x == null || x.isEmpty() || x.length() > 2 || !x.matches("^[0-9]*$")) {
            log.warn("[common] Captcha Invalid captcha name '{}' from {} (IP {})", x, requester, Tools.getRemoteIp(req));
            throw new ITHackerException("common-captcha-invalid-name");
        }

        // Get the captcha corresponding to ref
        InMemoryCaptcha imc = null;
        synchronized ( this.captchaStore ) {
            imc = this.captchaStore.get(ref);
        }
        if ( imc == null ) {
            log.warn("[common] Captcha Invalid ref '{}' from {} (IP {})", ref, requester, Tools.getRemoteIp(req));
            throw new ITHackerException("common-captcha-invalid-ref");
        }

        String imgName = null;
        try {
            int v = Integer.parseInt(x);
            if ( v < 0 || v > 15 ) {
                log.warn("[common] Invalid captcha name '{}' from {} (IP {})", x, requester, Tools.getRemoteIp(req));
                throw new ITHackerException("common-captcha-invalid-name");
            }
            imgName = imc.pad[v] + "";
        } catch (NumberFormatException nfe) {
            log.warn("[common] Invalid captcha name '{}' from {} (IP {})", x, requester, Tools.getRemoteIp(req));
            throw new ITHackerException("common-captcha-invalid-name");
        }

        // Build resource path and ensure it stays within expected folder
        final String resourcePath = "img/captcha/" + imgName + ".png";
        ClassPathResource res = new ClassPathResource(resourcePath);
        if (!res.exists()) {
            throw new ITNotFoundException("common-captcha-tile-missing");
        }

        BufferedImage source;
        try (InputStream is = res.getInputStream()) {
            if (is == null) {
                log.warn("[common] Captcha PNG '{}' not found", resourcePath);
                throw new ITNotFoundException("common-captcha-image-not-found");
            }
            // Ensure we work on a compatible ARGB image
            BufferedImage tmp = ImageIO.read(is);
            if (tmp == null) {
                log.error("[common] Captcha PNG '{}' could not be decoded", resourcePath);
                throw new ITParseException("common-captcha-image-decode-error");
            }
            source = new BufferedImage(tmp.getWidth(), tmp.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = source.createGraphics();
            try {
                // Draw original into ARGB buffer
                g.drawImage(tmp, 0, 0, null);
            } finally {
                g.dispose();
            }
        } catch (ITNotFoundException | ITParseException e) {
            throw e;
        } catch (Exception e) {
            log.error("[common] Captcha I/O error while reading '{}': {}", resourcePath, e.toString());
            throw new ITParseException("common-captcha-image-io-error");
        }

        // Apply Gaussian noise in-place
        // Seed is randomized per request to avoid deterministic patterns
        applyGaussianNoise(source, DEF_DENSITY, DEF_SIGMA, new Random());

        // Encode back to PNG
        byte[] out = null;
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream(8192)) {
            if (!ImageIO.write(source, "png", bos)) {
                log.error("[common] Captcha PNG writer failed for '{}'", resourcePath);
                throw new ITParseException("common-captcha-image-encode-error");
            }
            out = bos.toByteArray();
        } catch (Exception e) {
            log.error("[captcha] I/O error while encoding '{}': {}", resourcePath, e.toString());
            throw new ITParseException("captcha-image-io-error");
        }

        // Basic integrity check to avoid serving empty content
        if ( out.length == 0 ) {
            log.error("[common] Empty captcha '{}' content detected", x);
            throw new ITParseException("common-captcha-empty-content");
        }

        // Successful load
        return out;
    }

    // ========================================================
    // Submit response
    // ========================================================

    /**
     * Service - Submit captcha responses
     * @param ref - reference used to identify the captcha
     * @param imageIndex - the image index selected
     * @return true if the captcha is validated, false otherwise
     * @throws ITNotFoundException - when the captcha reference is invalid, and we go for a new trial
     */
    public boolean submitCaptchaResponses(
            String ref,
            String imageIndex,
            HttpServletRequest req
    ) throws ITNotFoundException {
        // Get the captcha corresponding to ref
        InMemoryCaptcha imc = null;
        synchronized ( this.captchaStore ) {
            imc = this.captchaStore.get(ref);
        }
        if ( imc == null ) {
            log.warn("[common] Invalid captcha ref '{}' from {} ", ref, Tools.getRemoteIp(req));
            Now.sleep(8+((new Random().nextInt()) % 7));
            return false;
        }

        // Validate input: only allow safe characters to prevent path traversal
        if (imageIndex == null || imageIndex.isEmpty() || imageIndex.length() > 2 || !imageIndex.matches("^[0-9]*$")) {
            log.warn("[common] Invalid captcha name '{}' from {}", imageIndex, Tools.getRemoteIp(req));
            Now.sleep(8+((new Random().nextInt()) % 7));
            return false;
        }

        try {
            int v = Integer.parseInt(imageIndex);
            if ( v < 0 || v > 15 ) {
                log.warn("[common] Invalid captcha name '{}' from {}", imageIndex, Tools.getRemoteIp(req));
                Now.sleep(8+((new Random().nextInt()) % 7));
                return false;
            }

            // We have a value
            boolean r = imc.addResponse(imc.pad[v]);
            if ( imc.response == 0 && !imc.validated ) throw new ITNotFoundException();
            return (r && imc.validated);

        } catch (NumberFormatException nfe) {
            log.warn("[common] Invalid captcha name '{}' from {}", imageIndex, Tools.getRemoteIp(req));
            Now.sleep(8+((new Random().nextInt()) % 7));
            return false;
        }

    }

    // ========================================================
    // Validation
    // ========================================================

    /**
     * Return true if the captcha identified by ref exists and is validated
     * @param ref
     * @return
     */
    public boolean isValid(String ref) {
        // Get the captcha corresponding to ref
        InMemoryCaptcha imc = null;
        synchronized ( this.captchaStore ) {
            imc = this.captchaStore.get(ref);
        }
        if ( imc == null ) {
            return false;
        }
        return imc.validated;
    }

    /**
     * Force the captcha identified by ref to be validated ( for test purposes )
     * @param ref
     */
    public void forceValidation(String ref) {
        // Get the captcha corresponding to ref
        InMemoryCaptcha imc = null;
        synchronized ( this.captchaStore ) {
            imc = this.captchaStore.get(ref);
        }
        if ( imc != null ) {
            imc.forceValidation();
        } else {
            // we need to create the captcha to force validation
            InMemoryCaptcha newImc = new InMemoryCaptcha(ref);
            newImc.forceValidation();
            synchronized ( this.captchaStore ) {
                this.captchaStore.put(ref, newImc);
            }
        }
    }

}
