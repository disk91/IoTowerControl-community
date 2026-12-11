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

package com.disk91.capture.api.interfaces;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device statistics - radio period", description = "Radio quality of the frames received during one period (10 minutes by default)")
public class CaptureStatsRadioResponseItf {

    @Schema(
            description = "Start of the period, ms since epoch (UTC)",
            example = "1796590800000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long startMs;

    @Schema(
            description = "Number of frames received during the period",
            example = "1",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int frames;

    @Schema(
            description = "Number of frames lost detected during the period",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long lost;

    @Schema(
            description = "Best RSSI received during the period in dBm, null without radio data",
            example = "-97",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer bestRssi;

    @Schema(
            description = "Best SNR received during the period in dB, null without radio data",
            example = "7.5",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Double bestSnr;

    @Schema(
            description = "Minimum number of network stations that received a frame, null without radio data",
            example = "1",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer stationsMin;

    @Schema(
            description = "Maximum number of network stations that received a frame, null without radio data",
            example = "4",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer stationsMax;

    @Schema(
            description = "Average number of network stations that received a frame, null without radio data",
            example = "2.5",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Double stationsAvg;

    @Schema(
            description = "Average theoretical noise floor in dBm (RSSI - SNR of the station with the best RSSI), null without radio data",
            example = "-117.5",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Double noiseFloor;


    // ==========================
    // Getters & Setters

    public long getStartMs() {
        return startMs;
    }

    public void setStartMs(long startMs) {
        this.startMs = startMs;
    }

    public int getFrames() {
        return frames;
    }

    public void setFrames(int frames) {
        this.frames = frames;
    }

    public long getLost() {
        return lost;
    }

    public void setLost(long lost) {
        this.lost = lost;
    }

    public Integer getBestRssi() {
        return bestRssi;
    }

    public void setBestRssi(Integer bestRssi) {
        this.bestRssi = bestRssi;
    }

    public Double getBestSnr() {
        return bestSnr;
    }

    public void setBestSnr(Double bestSnr) {
        this.bestSnr = bestSnr;
    }

    public Integer getStationsMin() {
        return stationsMin;
    }

    public void setStationsMin(Integer stationsMin) {
        this.stationsMin = stationsMin;
    }

    public Integer getStationsMax() {
        return stationsMax;
    }

    public void setStationsMax(Integer stationsMax) {
        this.stationsMax = stationsMax;
    }

    public Double getStationsAvg() {
        return stationsAvg;
    }

    public void setStationsAvg(Double stationsAvg) {
        this.stationsAvg = stationsAvg;
    }

    public Double getNoiseFloor() {
        return noiseFloor;
    }

    public void setNoiseFloor(Double noiseFloor) {
        this.noiseFloor = noiseFloor;
    }

}
