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
package com.disk91.devices.interfaces;

import java.util.List;

/**
 * DeviceFamilyFilter - Access rights and search criteria used to query device families.
 * Access part: families are visible when public, owned by ownerLogin, or shared with one of the groups.
 * When allAccess is true (god admin), no visibility restriction is applied.
 * Criteria part: every null / empty criterion is ignored. Values are expected already normalized.
 *
 * @param ownerLogin - login of the requesting user
 * @param groups - groups (including ACL and virtual groups) of the requesting user
 * @param allAccess - true to bypass the visibility restriction
 * @param scope - optional scope filter
 * @param vendor - optional vendor (exact match)
 * @param type - optional type (exact match on one of the family types)
 * @param model - optional model (exact match)
 * @param version - optional version (exact match)
 * @param tags - optional tags, all must be present on the family
 * @param name - optional name filter, case-insensitive contains
 */
public record DeviceFamilyFilter(
        String ownerLogin,
        List<String> groups,
        boolean allAccess,
        DeviceFamilyScope scope,
        String vendor,
        String type,
        String model,
        String version,
        List<String> tags,
        String name
) {

    /**
     * Hierarchy level used to retrieve the distinct values of a hierarchy field
     */
    public enum HierarchyLevel {
        VENDOR("hierarchy.vendor"),
        TYPE("hierarchy.type"),
        MODEL("hierarchy.model"),
        VERSION("hierarchy.version");

        private final String field;

        HierarchyLevel(String field) {
            this.field = field;
        }

        public String getField() {
            return field;
        }
    }
}
