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
package com.disk91.data.services;

import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Conversion of the decoded values (JSON) into the stored values, according to the type of the family field, and back
 * from the stored / decrypted form. Stored types: Long (integer), Double (double), Boolean, String, a List of them for
 * an array field.
 */
public class DataValueConverter {

    private DataValueConverter() {}

    /**
     * Convert a decoded JSON value into the stored value of a field. The conversion is tolerant: a number given as a
     * string is accepted, a double without decimal part is accepted as an integer, 0 / 1 and "true" / "false" are
     * accepted as booleans, a scalar is accepted for an array field (array of one value). A string longer than the
     * limit is truncated.
     * @param n - decoded JSON value, not null
     * @param type - field type
     * @param isArray - the field is an array
     * @param maxString - maximum length of a string value
     * @param maxArray - maximum number of values of an array
     * @return Long, Double, Boolean, String or a List of them
     * @throws ITParseException - when the value does not match the type (data-value-invalid) or the array is too large (data-array-too-large)
     */
    public static Object fromJson(JsonNode n, DeviceFamilyFieldType type, boolean isArray, int maxString, int maxArray) throws ITParseException {
        if ( n == null || n.isNull() || n.isMissingNode() || type == null ) throw new ITParseException("data-value-invalid");
        if ( isArray ) {
            ArrayList<Object> r = new ArrayList<>();
            if ( !n.isArray() ) {
                r.add(scalarFromJson(n, type, maxString));
                return r;
            }
            if ( n.size() > maxArray ) throw new ITParseException("data-array-too-large");
            for ( JsonNode e : n ) r.add(scalarFromJson(e, type, maxString));
            return r;
        }
        // An object or an array is only accepted as a string field (JSON text)
        if ( (n.isArray() || n.isObject()) && type != DeviceFamilyFieldType.STRING ) throw new ITParseException("data-value-invalid");
        return scalarFromJson(n, type, maxString);
    }

    /**
     * Convert a decoded JSON scalar into the stored value of the given type
     * @param n - JSON value
     * @param type - field type
     * @param maxString - maximum length of a string value
     * @return Long, Double, Boolean or String
     * @throws ITParseException - when the value does not match the type
     */
    protected static Object scalarFromJson(JsonNode n, DeviceFamilyFieldType type, int maxString) throws ITParseException {
        if ( n == null || n.isNull() || n.isMissingNode() ) throw new ITParseException("data-value-invalid");
        switch ( type ) {
            case INTEGER -> {
                if ( n.isIntegralNumber() ) {
                    if ( !n.canConvertToLong() ) throw new ITParseException("data-value-invalid");
                    return n.longValue();
                }
                if ( n.isNumber() ) return integralDouble(n.doubleValue());
                if ( n.isTextual() ) return parseLong(n.textValue());
                throw new ITParseException("data-value-invalid");
            }
            case DOUBLE -> {
                if ( n.isNumber() ) return finiteDouble(n.doubleValue());
                if ( n.isTextual() ) return parseDouble(n.textValue());
                throw new ITParseException("data-value-invalid");
            }
            case BOOLEAN -> {
                if ( n.isBoolean() ) return n.booleanValue();
                if ( n.isIntegralNumber() && (n.longValue() == 0 || n.longValue() == 1) ) return n.longValue() == 1;
                if ( n.isTextual() ) return parseBoolean(n.textValue());
                throw new ITParseException("data-value-invalid");
            }
            case STRING -> {
                String s = ( n.isTextual() ) ? n.textValue() : ( n.isValueNode() ) ? n.asText() : n.toString();
                return ( s.length() > maxString ) ? s.substring(0, maxString) : s;
            }
            default -> throw new ITParseException("data-value-invalid");
        }
    }

    /**
     * Convert a stored value given as a string (decrypted value) back into its native type
     * @param s - string value
     * @param type - field type
     * @return Long, Double, Boolean or String
     * @throws ITParseException - when the value does not match the type
     */
    public static Object fromString(String s, DeviceFamilyFieldType type) throws ITParseException {
        if ( s == null || type == null ) throw new ITParseException("data-value-invalid");
        return switch ( type ) {
            case INTEGER -> parseLong(s);
            case DOUBLE -> parseDouble(s);
            case BOOLEAN -> parseBoolean(s);
            case STRING -> s;
            default -> throw new ITParseException("data-value-invalid");
        };
    }

    /**
     * True when the values of a field are displayed as a chart: a numeric value, not an array
     * @param type - field type
     * @param isArray - the field is an array
     * @return true for a numeric non array field
     */
    public static boolean isChartable(DeviceFamilyFieldType type, boolean isArray) {
        return type != null && type.isNumeric() && !isArray;
    }

    // ----------------------------------------------

    private static long integralDouble(double d) throws ITParseException {
        if ( !Double.isFinite(d) || d != Math.rint(d) || d > Long.MAX_VALUE || d < Long.MIN_VALUE ) throw new ITParseException("data-value-invalid");
        return (long) d;
    }

    private static double finiteDouble(double d) throws ITParseException {
        if ( !Double.isFinite(d) ) throw new ITParseException("data-value-invalid");
        return d;
    }

    private static long parseLong(String s) throws ITParseException {
        String t = s.trim();
        try {
            return Long.parseLong(t);
        } catch (NumberFormatException x) {
            try {
                return integralDouble(Double.parseDouble(t));
            } catch (NumberFormatException y) {
                throw new ITParseException("data-value-invalid");
            }
        }
    }

    private static double parseDouble(String s) throws ITParseException {
        try {
            return finiteDouble(Double.parseDouble(s.trim()));
        } catch (NumberFormatException x) {
            throw new ITParseException("data-value-invalid");
        }
    }

    private static boolean parseBoolean(String s) throws ITParseException {
        String t = s.trim().toLowerCase();
        return switch ( t ) {
            case "true", "1" -> true;
            case "false", "0" -> false;
            default -> throw new ITParseException("data-value-invalid");
        };
    }

    /**
     * Copy a list value into a list of strings, used to encrypt an array value by value
     * @param values - list of values
     * @return the string representation of each value
     */
    public static List<String> toStrings(List<?> values) {
        ArrayList<String> r = new ArrayList<>(values.size());
        for ( Object o : values ) r.add(String.valueOf(o));
        return r;
    }
}
