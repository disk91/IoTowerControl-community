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
package com.disk91.users.services;

import com.disk91.common.services.PrivCaptchaService;
import com.disk91.users.config.UsersConfig;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PrivUserWrapperService {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    @Autowired
    protected PrivCaptchaService privCaptchaService;

    @Autowired
    protected UsersConfig usersConfig;

    @PostConstruct
    private void initPrivUserWrapperService() {
        // Make sure the service is initialized
        log.info("[users] [nce] initPrivUserWrapperService");
    }

    /**
     * Function to verify captcha during user registration, return true if captcha is valid
     * false if not correctly completed.
     *
     * @param secret
     * @return
     */
    public boolean userRegistrationVerifyCaptcha(String secret) {
        if ( usersConfig.isUsersNceEnableCaptcha() ) {
            return privCaptchaService.isValid(secret);
        }
        return true;
    }

    /**
     * Function to force captcha validation (for example for tests)
     * @param secret
     */
    public void userRegistrationForceCaptcha(String secret) {
        privCaptchaService.forceValidation(secret);
    }

}
