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

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device location update", description = "Static location of a device (DevLocation), only accepted when the location is not dynamic. The date is set by the server, the H3 cell is computed.")
public class DeviceLocationBody {

    @Schema(
            description = "Latitude in degrees (WGS84), from a map click, a resolved address or typed",
            example = "48.8566",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected double latitude;

    @Schema(
            description = "Longitude in degrees (WGS84)",
            example = "2.3522",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected double longitude;

    @Schema(
            description = "Altitude to sea level in meters",
            example = "35.0",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected double altitude;

    @Schema(
            description = "Accuracy in meters (10 for an exact address)",
            example = "10.0",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected double accuracy;

    @Schema(
            description = "Floor, number or name (2nd floor, B1, roof...), empty for none",
            example = "2",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String floor;

    @Schema(
            description = "Location context like a building or site name, or the id of a custom map; empty for a global location",
            example = "Building A",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String referential;


    // ==========================
    // Getters & Setters

    public double getLatitude() {
        return latitude;
    }

    public void setLatitude(double latitude) {
        this.latitude = latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public void setLongitude(double longitude) {
        this.longitude = longitude;
    }

    public double getAltitude() {
        return altitude;
    }

    public void setAltitude(double altitude) {
        this.altitude = altitude;
    }

    public double getAccuracy() {
        return accuracy;
    }

    public void setAccuracy(double accuracy) {
        this.accuracy = accuracy;
    }

    public String getFloor() {
        return floor;
    }

    public void setFloor(String floor) {
        this.floor = floor;
    }

    public String getReferential() {
        return referential;
    }

    public void setReferential(String referential) {
        this.referential = referential;
    }

}
