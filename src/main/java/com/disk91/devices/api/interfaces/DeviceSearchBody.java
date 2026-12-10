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

package com.disk91.devices.api.interfaces;

import com.disk91.devices.interfaces.DeviceState;
import java.util.List;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device search", description = "Device search criteria, all optional and combined with AND")
public class DeviceSearchBody {

    @Schema(
            description = "Restrict the search to this group (shortId), the requester must have a device role on it; empty to search all the accessible groups",
            example = "JHSLJKZHDJZLn54561",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String groupId;

    @Schema(
            description = "With groupId, also search the sub-groups of the group",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean includeSubGroups;

    @Schema(
            description = "Part of the device name, case insensitive",
            example = "sensor",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String name;

    @Schema(
            description = "Exact value of one of the identifiers: id, public id, hardware id, near field id, customer id, onboarding id, data stream id, communication id",
            example = "70B3D57ED0001234",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String anyId;

    @Schema(
            description = "Attribute key; encrypted values are not searchable, use clear_ / chide_ keys for searchable values",
            example = "clear_site",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String attributeKey;

    @Schema(
            description = "Attribute value, exact match, requires attributeKey",
            example = "paris",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String attributeValue;

    @ArraySchema(schema = @Schema(implementation = DeviceState.class), arraySchema = @Schema(description = "Device states, one of them", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<DeviceState> states;

    @ArraySchema(schema = @Schema(implementation = String.class), arraySchema = @Schema(description = "Device tags, all of them", requiredMode = Schema.RequiredMode.NOT_REQUIRED))
    protected List<String> tags;

    @Schema(
            description = "When no state is given, search all the states. By default the LOST, TRASHED and DELETED devices " +
                    "are hidden; they are also returned when explicitly listed in states",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected boolean allStates;

    @Schema(
            description = "Sort: name (default), lastSeen, batteryLevel, firmwareVersion. Applies on the displayed device " +
                    "(the master device for an instance); devices without value are always at the end",
            example = "lastSeen",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String sort;

    @Schema(
            description = "Order: asc or desc; default desc for lastSeen (most recent first), asc otherwise",
            example = "desc",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String order;

    @Schema(
            description = "Page number starting at 0",
            example = "0",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int page;

    @Schema(
            description = "Page size, 0 for the default size",
            example = "50",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected int size;


    // ==========================
    // Getters & Setters

    public String getGroupId() {
        return groupId;
    }

    public void setGroupId(String groupId) {
        this.groupId = groupId;
    }

    public boolean isIncludeSubGroups() {
        return includeSubGroups;
    }

    public void setIncludeSubGroups(boolean includeSubGroups) {
        this.includeSubGroups = includeSubGroups;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getAnyId() {
        return anyId;
    }

    public void setAnyId(String anyId) {
        this.anyId = anyId;
    }

    public String getAttributeKey() {
        return attributeKey;
    }

    public void setAttributeKey(String attributeKey) {
        this.attributeKey = attributeKey;
    }

    public String getAttributeValue() {
        return attributeValue;
    }

    public void setAttributeValue(String attributeValue) {
        this.attributeValue = attributeValue;
    }

    public List<DeviceState> getStates() {
        return states;
    }

    public void setStates(List<DeviceState> states) {
        this.states = states;
    }

    public List<String> getTags() {
        return tags;
    }

    public void setTags(List<String> tags) {
        this.tags = tags;
    }

    public String getSort() {
        return sort;
    }

    public void setSort(String sort) {
        this.sort = sort;
    }

    public String getOrder() {
        return order;
    }

    public void setOrder(String order) {
        this.order = order;
    }

    public boolean isAllStates() {
        return allStates;
    }

    public void setAllStates(boolean allStates) {
        this.allStates = allStates;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }

}
