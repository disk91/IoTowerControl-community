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

/**
 * Device characteristic carried by a device family field marked isDeviceCharacteristic. The characteristic is given by
 * the unit of the field: its last known value is kept in the device.
 * - battery: voltage (mV, V) stored in batteryLevel (mV), level (percent) stored in batteryPercent
 * - position: latitude, longitude, altitude, accuracy_meter stored in the device location
 */
public enum DeviceCharacteristic {
    BATTERY_VOLTAGE,
    BATTERY_LEVEL,
    LATITUDE,
    LONGITUDE,
    ALTITUDE,
    LOCATION_ACCURACY;

    /**
     * Get the device characteristic corresponding to a field unit
     * @param unit - unit of the field
     * @return the characteristic, null when the unit can't be a device characteristic
     */
    public static DeviceCharacteristic fromUnit(DeviceFamilyFieldUnit unit) {
        if ( unit == null ) return null;
        return switch ( unit ) {
            case MILLI_VOLT, VOLT -> BATTERY_VOLTAGE;
            case PERCENT -> BATTERY_LEVEL;
            case LATITUDE -> LATITUDE;
            case LONGITUDE -> LONGITUDE;
            case ALTITUDE -> ALTITUDE;
            case ACCURACY_METER -> LOCATION_ACCURACY;
            default -> null;
        };
    }

    /**
     * True when the characteristic is a part of the device position
     * @return true for latitude, longitude, altitude and accuracy
     */
    public boolean isPosition() {
        return this == LATITUDE || this == LONGITUDE || this == ALTITUDE || this == LOCATION_ACCURACY;
    }
}
