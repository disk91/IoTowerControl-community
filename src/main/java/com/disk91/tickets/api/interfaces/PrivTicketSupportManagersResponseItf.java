/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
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
package com.disk91.tickets.api.interfaces;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;


/**
 * PrivTicketSupportManagersResponseItf - Returns the list of support managers to assign tickets
 */
@Tag(name = "Support Manager List", description = "Get the list of support managers to assign tickets")
public class PrivTicketSupportManagersResponseItf {

    @Schema(
            description = "Support manager login",
            example = "CE2156AF...",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String supportManagerLogin;


    @Schema(
            description = "Support manager full name (when available)",
            example = "john.doe@foo.bar",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String supportManagerFullName;


    // ==========================
    // Constructors

    // ==========================
    // Getters & Setters


    public String getSupportManagerLogin() {
        return supportManagerLogin;
    }

    public void setSupportManagerLogin(String supportManagerLogin) {
        this.supportManagerLogin = supportManagerLogin;
    }

    public String getSupportManagerFullName() {
        return supportManagerFullName;
    }

    public void setSupportManagerFullName(String supportManagerFullName) {
        this.supportManagerFullName = supportManagerFullName;
    }
}
