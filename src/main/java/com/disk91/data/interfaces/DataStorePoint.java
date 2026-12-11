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
package com.disk91.data.interfaces;

import com.disk91.devices.interfaces.DeviceFamilyAggregation;
import com.disk91.devices.interfaces.DeviceFamilyFieldType;
import com.disk91.devices.mdb.entities.sub.DevFamilyField;

/**
 * One data point to store with DataStoreService: a value of a device with its description (name, type, aggregation,
 * array, encryption) and its time. The description can be given by the caller (data from another source, computed
 * data) or taken from a field of the device family.
 * <pre>
 * DataStorePoint.of("dewPoint", DeviceFamilyFieldType.DOUBLE, DeviceFamilyAggregation.AVG_MIN_MAX, 12.4).at(timeMs)
 * DataStorePoint.fromField(familyField, value)
 * </pre>
 */
public class DataStorePoint {

    // Field name, same rule as the device family field names
    protected String name;

    // Value type, the value is converted into this type
    protected DeviceFamilyFieldType type;

    // Aggregation of the value, gives the storage collection (NONE when null)
    protected DeviceFamilyAggregation aggregation = DeviceFamilyAggregation.NONE;

    // The value is a list of values of the type
    protected boolean isArray = false;

    // The value is stored encrypted with the device key
    protected boolean encrypted = false;

    // Real UTC time of the value (ms since epoch), 0 for the time of the storage
    protected long timeMs = 0;

    // Value: number, boolean, string, or a list / array of them for an array
    protected Object value;

    /**
     * Data point described by the caller
     * @param name - field name
     * @param type - value type
     * @param aggregation - aggregation, NONE when null
     * @param value - value
     * @return the data point, time of the storage, not an array, not encrypted
     */
    public static DataStorePoint of(String name, DeviceFamilyFieldType type, DeviceFamilyAggregation aggregation, Object value) {
        DataStorePoint p = new DataStorePoint();
        p.name = name;
        p.type = type;
        p.aggregation = ( aggregation != null ) ? aggregation : DeviceFamilyAggregation.NONE;
        p.value = value;
        return p;
    }

    /**
     * Data point described by a field of the device family (name, type, aggregation, array, encryption)
     * @param field - device family field
     * @param value - value
     * @return the data point, time of the storage
     */
    public static DataStorePoint fromField(DevFamilyField field, Object value) {
        DataStorePoint p = of(field.getName(), field.getType(), field.getAggregation(), value);
        p.isArray = field.getIsArray();
        p.encrypted = field.getEncrypted();
        return p;
    }

    /**
     * Set the time of the value
     * @param timeMs - real UTC time (ms since epoch), 0 for the time of the storage
     * @return this data point
     */
    public DataStorePoint at(long timeMs) {
        this.timeMs = timeMs;
        return this;
    }

    /**
     * The value is a list of values of the type
     * @return this data point
     */
    public DataStorePoint asArray() {
        this.isArray = true;
        return this;
    }

    /**
     * Store the value encrypted with the device key
     * @return this data point
     */
    public DataStorePoint encrypted() {
        this.encrypted = true;
        return this;
    }

    // ==========================
    // Getters

    public String getName() {
        return name;
    }

    public DeviceFamilyFieldType getType() {
        return type;
    }

    public DeviceFamilyAggregation getAggregation() {
        return aggregation;
    }

    public boolean isArray() {
        return isArray;
    }

    public boolean isEncrypted() {
        return encrypted;
    }

    public long getTimeMs() {
        return timeMs;
    }

    public Object getValue() {
        return value;
    }
}
