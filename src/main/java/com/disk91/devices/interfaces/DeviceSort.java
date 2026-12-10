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

import java.util.Locale;

/**
 * Sort orders of the device lists. The value of the API (sort parameter) is the name given here, the sort applies on
 * the displayed device (the master device for an instance). The devices without value (never seen, unknown battery,
 * no firmware version, no name) are always at the end, whatever the order; equal values are sorted by name then id.
 */
public enum DeviceSort {
    NAME("name", "name", true),
    LAST_SEEN("lastSeen", "lastSeenDateMs", false),
    BATTERY_LEVEL("batteryLevel", "batteryLevel", true),
    FIRMWARE_VERSION("firmwareVersion", "firmwareVersion", true);

    private final String apiName;
    private final String field;
    private final boolean defaultAscending;

    DeviceSort(String apiName, String field, boolean defaultAscending) {
        this.apiName = apiName;
        this.field = field;
        this.defaultAscending = defaultAscending;
    }

    /**
     * @return the value used in the API
     */
    public String getApiName() {
        return apiName;
    }

    /**
     * @return the database field of the device
     */
    public String getField() {
        return field;
    }

    /**
     * @return the order applied when none is given: most recent first for lastSeen, ascending otherwise
     */
    public boolean isDefaultAscending() {
        return defaultAscending;
    }

    /**
     * Get a sort from its API value
     * @param apiName - API value, case sensitive
     * @return the sort, null when unknown
     */
    public static DeviceSort fromApiName(String apiName) {
        if ( apiName == null ) return null;
        for ( DeviceSort s : values() ) {
            if ( s.apiName.equals(apiName) ) return s;
        }
        return null;
    }

    /**
     * Sort and direction of a device list
     * @param sort - sort field
     * @param ascending - true for ascending order
     */
    public record Order(DeviceSort sort, boolean ascending) {

        public static final Order DEFAULT = new Order(NAME, true);

        /**
         * Parse the API parameters
         * @param sort - sort value, null or empty for name
         * @param order - asc / desc (case insensitive), null or empty for the default order of the sort
         * @return the order, null when one of the values is unknown
         */
        public static Order parse(String sort, String order) {
            DeviceSort s = ( sort == null || sort.isBlank() ) ? NAME : fromApiName(sort.trim());
            if ( s == null ) return null;
            if ( order == null || order.isBlank() ) return new Order(s, s.isDefaultAscending());
            return switch ( order.trim().toLowerCase(Locale.ROOT) ) {
                case "asc" -> new Order(s, true);
                case "desc" -> new Order(s, false);
                default -> null;
            };
        }
    }
}
