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
 * DeviceFamilyDecoderType - How raw device data is decoded.
 * OBJECT     : data is decoded upstream and found as an object in the device frame (implemented).
 * JAVASCRIPT : raw data parsed by a javascript function (not yet implemented).
 * YAML_STD   : parsing described in yaml documents (not yet implemented).
 * UNKNOWN    : value received from the API not matching a known decoder, always rejected.
 */
public enum DeviceFamilyDecoderType {
    OBJECT("object", true),
    JAVASCRIPT("javascript", false),
    YAML_STD("yaml_std", false),

    UNKNOWN("unknown", false);

    private final String value;
    private final boolean implemented;

    DeviceFamilyDecoderType(String value, boolean implemented) {
        this.value = value;
        this.implemented = implemented;
    }

    /**
     * Get the external (JSON) representation of the decoder type
     * @return the decoder type as exposed by the API
     */
    @JsonValue
    public String getValue() {
        return value;
    }

    /**
     * Return true when the platform currently supports this decoder type
     * @return true when the decoder is implemented
     */
    public boolean isImplemented() {
        return implemented;
    }

    /**
     * Convert an external representation into the enum, case-insensitive
     * @param v - external value
     * @return the matching decoder type or UNKNOWN when not recognized
     */
    @JsonCreator
    public static DeviceFamilyDecoderType fromValue(String v) {
        if ( v == null ) return null;
        for ( DeviceFamilyDecoderType d : values() ) {
            if ( d.value.equalsIgnoreCase(v.trim()) ) return d;
        }
        return UNKNOWN;
    }
}
