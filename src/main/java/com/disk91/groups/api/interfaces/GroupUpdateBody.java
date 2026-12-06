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
package com.disk91.groups.api.interfaces;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Group Update", description = "Request Group Update, null fields are not modified")
@JsonIgnoreProperties(ignoreUnknown = true)
public class GroupUpdateBody {

    @Schema(
            description = "New name of the group, null to keep the current one",
            example = "My Devices",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String name;

    @Schema(
            description = "New description of the group, null to keep the current one",
            example = "My favorite Devices",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String description;

    @Schema(
            description = "True when this group is suitable for alerting, null to keep the current value",
            example = "true",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Boolean alertGroup;

    @Schema(
            description = "Default device family id for the devices created in this group. Null to keep the current " +
                    "value, empty string to remove it. The requester must be able to use the family: public family, " +
                    "shared family visible to the requester or personal family owned by the requester",
            example = "665f1c2e8a4b2a6d3c9e0f12",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String defaultFamily;

    // ==========================
    // Getters & Setters

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Boolean getAlertGroup() {
        return alertGroup;
    }

    public void setAlertGroup(Boolean alertGroup) {
        this.alertGroup = alertGroup;
    }

    public String getDefaultFamily() {
        return defaultFamily;
    }

    public void setDefaultFamily(String defaultFamily) {
        this.defaultFamily = defaultFamily;
    }
}
