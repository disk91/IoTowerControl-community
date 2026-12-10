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

package com.disk91.common.api.interfaces;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Address geocoding candidate", description = "One of the positions matching the address")
public class AddressGeocodingResultItf {

    @Schema(
            description = "Address as resolved by the geocoding service",
            example = "10 Rue de Rivoli, 75004 Paris, France",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String formattedAddress;

    @Schema(
            description = "Latitude in degrees",
            example = "48.8556",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected double latitude;

    @Schema(
            description = "Longitude in degrees",
            example = "2.3580",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected double longitude;

    @Schema(
            description = "Estimated accuracy in meters (10 for an exact address, half of the area diagonal otherwise)",
            example = "10",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int accuracy;

    @Schema(
            description = "Precision of the result: ROOFTOP, RANGE_INTERPOLATED, GEOMETRIC_CENTER, APPROXIMATE",
            example = "ROOFTOP",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String locationType;

    @Schema(
            description = "Identifier of the place at the geocoding service",
            example = "ChIJ...",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String placeId;


    // ==========================
    // Getters & Setters

    public String getFormattedAddress() {
        return formattedAddress;
    }

    public void setFormattedAddress(String formattedAddress) {
        this.formattedAddress = formattedAddress;
    }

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

    public int getAccuracy() {
        return accuracy;
    }

    public void setAccuracy(int accuracy) {
        this.accuracy = accuracy;
    }

    public String getLocationType() {
        return locationType;
    }

    public void setLocationType(String locationType) {
        this.locationType = locationType;
    }

    public String getPlaceId() {
        return placeId;
    }

    public void setPlaceId(String placeId) {
        this.placeId = placeId;
    }

}
