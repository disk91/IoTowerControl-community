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
package com.disk91.contacts.api.interfaces;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.List;

/**
 * PrivContactListResponseItf - Paginated response for contact list queries.
 * Wraps a page of PrivContactAbstractResponseItf with pagination metadata.
 */
@Tag(name = "Contact list response", description = "Paginated list of contacts owned by the authenticated user")
public class PrivContactListResponseItf {

    @Schema(
            description = "Total number of contacts owned by the user",
            example = "42",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long total;

    @Schema(
            description = "Current page index (0-based)",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int page;

    @Schema(
            description = "Number of records per page (1-100)",
            example = "25",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int size;

    @ArraySchema(schema = @Schema(implementation = PrivContactAbstractResponseItf.class))
    @Schema(
            description = "Contacts on this page, sorted by modification date descending",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected List<PrivContactAbstractResponseItf> contacts;


    // ==========================
    // Getters & Setters

    public long getTotal() { return total; }
    public void setTotal(long total) { this.total = total; }

    public int getPage() { return page; }
    public void setPage(int page) { this.page = page; }

    public int getSize() { return size; }
    public void setSize(int size) { this.size = size; }

    public List<PrivContactAbstractResponseItf> getContacts() { return contacts; }
    public void setContacts(List<PrivContactAbstractResponseItf> contacts) { this.contacts = contacts; }
}