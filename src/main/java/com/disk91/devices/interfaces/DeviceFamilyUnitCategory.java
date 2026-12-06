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

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * DeviceFamilyUnitCategory - Category of a data field unit, used to group and search the units.
 * The declaration order is the display order. The i18n key of a category is given by getSlug().
 * UNKNOWN is used for any value received from the API not matching a known category, always rejected.
 */
public enum DeviceFamilyUnitCategory {
    GENERIC("generic"),
    TEMPERATURE("temperature"),
    HYGROMETRY("hygrometry"),
    PRESSURE("pressure"),
    MAGNETIC_FIELD("magnetic_field"),
    ELECTRICITY("electricity"),
    ELECTROMAGNETIC_FIELD("electromagnetic_field"),
    ENERGY("energy"),
    ELECTRICAL_COMPONENT("electrical_component"),
    FREQUENCY("frequency"),
    TIME("time"),
    LIGHT("light"),
    ENVIRONMENT("environment"),
    MOTION("motion"),
    MASS_FORCE("mass_force"),
    DISTANCE("distance"),
    AREA("area"),
    VOLUME("volume"),
    FLOW("flow"),
    DATA_RATE("data_rate"),
    DATA_SIZE("data_size"),
    SPEED("speed"),
    ANGLE("angle"),
    POSITIONING("positioning"),
    CHEMISTRY("chemistry"),
    RADIOACTIVITY("radioactivity"),
    CURRENCY("currency"),

    UNKNOWN("unknown");

    private final String value;

    DeviceFamilyUnitCategory(String value) {
        this.value = value;
    }

    /**
     * Get the external (JSON) representation of the category
     * @return the category as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Get the i18n key of the category name
     * @return kebab-case i18n key
     */
    public String getSlug() {
        return "dev-unit-cat-" + name().toLowerCase().replace('_', '-');
    }

    /**
     * Convert an external representation into the enum, case-insensitive
     * @param v - external value
     * @return the matching category or UNKNOWN when not recognized
     */
    @JsonCreator
    public static DeviceFamilyUnitCategory fromValue(String v) {
        if ( v == null ) return null;
        for ( DeviceFamilyUnitCategory c : values() ) {
            if ( c.value.equalsIgnoreCase(v.trim()) ) return c;
        }
        return UNKNOWN;
    }
}
