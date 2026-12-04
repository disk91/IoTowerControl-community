package com.disk91.common.interfaces.chirpstack.sub;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)

public class ChirpstackGwLocation {
    /*
    location {
        latitude:45.291898
        longitude:-75.86377,
        altitude: 0
    }
     */

    private double latitude;
    private double longitude;
    private int altitude;

    // ---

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

    public int getAltitude() {
        return altitude;
    }

    public void setAltitude(int altitude) {
        this.altitude = altitude;
    }
}
