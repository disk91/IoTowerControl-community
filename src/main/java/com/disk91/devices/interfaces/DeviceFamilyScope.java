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
 * DeviceFamilyScope - Visibility scope of a device family.
 * PERSONAL : owned by a user, only this user can access it.
 * SHARED   : shared with a list of groups, members of these groups (and parent groups) can read it.
 * PUBLIC   : readable by everyone, used to build a device family library.
 * UNKNOWN  : value received from the API not matching any known scope, always rejected.
 */
public enum DeviceFamilyScope {
    PERSONAL("personal"),
    SHARED("shared"),
    PUBLIC("public"),

    UNKNOWN("unknown");

    private final String value;

    DeviceFamilyScope(String value) {
        this.value = value;
    }

    /**
     * Get the external (JSON) representation of the scope
     * @return the scope as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Convert an external representation into the enum, case-insensitive
     * @param v - external value
     * @return the matching scope or UNKNOWN when not recognized
     */
    @JsonCreator
    public static DeviceFamilyScope fromValue(String v) {
        if ( v == null ) return null;
        for ( DeviceFamilyScope s : values() ) {
            if ( s.value.equalsIgnoreCase(v.trim()) ) return s;
        }
        return UNKNOWN;
    }
}
