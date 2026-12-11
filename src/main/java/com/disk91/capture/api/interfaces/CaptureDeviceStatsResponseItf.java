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

import java.util.List;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;

@Tag(name = "Device statistics", description = "Statistics of a device over the last hours (24h by default), computed from the received frames")
public class CaptureDeviceStatsResponseItf {

    @Schema(
            description = "Device id",
            example = "6b1af08b87c5ad6b63dcaff4",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String deviceId;

    @Schema(
            description = "Start of the period covered, ms since epoch (start of the oldest radio period)",
            example = "1796504400000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long fromMs;

    @Schema(
            description = "End of the period covered: time of the computation",
            example = "1796590920000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long toMs;

    @Schema(
            description = "Duration of a radio period in minutes",
            example = "10",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int bucketMinutes;

    @Schema(
            description = "Time of the last update of the statistics, they are updated at most every 5 minutes by default",
            example = "1796590920000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long computedAtMs;

    @Schema(
            description = "Time from which a new call updates the statistics",
            example = "1796591220000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long nextRefreshMs;

    @Schema(
            description = "True when the number of frames read has been limited (protection), the values are partial",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean truncated;

    @Schema(
            description = "Number of frames received over the period",
            example = "144",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long framesReceived;

    @Schema(
            description = "Number of frames lost over the period, from the missing frame counters",
            example = "3",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long framesLost;

    @Schema(
            description = "Theoretical number of frames: received + lost. Loss rate = lost / theoretical",
            example = "147",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long framesTheoretical;

    @Schema(
            description = "Best RSSI over the period in dBm, null without radio data",
            example = "-85",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer bestRssi;

    @Schema(
            description = "Best SNR over the period in dB, null without radio data",
            example = "9.25",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Double bestSnr;

    @Schema(
            description = "Minimum number of stations that received a frame, null without radio data",
            example = "1",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer stationsMin;

    @Schema(
            description = "Maximum number of stations that received a frame, null without radio data",
            example = "5",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer stationsMax;

    @Schema(
            description = "Average number of stations that received a frame, null without radio data",
            example = "2.3",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Double stationsAvg;

    @Schema(
            description = "Average theoretical noise floor over the period in dBm, null without radio data",
            example = "-118.2",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Double noiseFloor;

    @ArraySchema(schema = @Schema(implementation = CaptureStatsHourResponseItf.class), arraySchema = @Schema(description = "Frames received and lost per hour, oldest first, empty hours included. The first hour can be partial (start of the period)", requiredMode = Schema.RequiredMode.REQUIRED))
    protected List<CaptureStatsHourResponseItf> hours = new ArrayList<>();

    @ArraySchema(schema = @Schema(implementation = CaptureStatsRadioResponseItf.class), arraySchema = @Schema(description = "Radio quality per period (10 minutes by default), oldest first, empty periods included", requiredMode = Schema.RequiredMode.REQUIRED))
    protected List<CaptureStatsRadioResponseItf> radio = new ArrayList<>();


    // ==========================
    // Getters & Setters

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public long getFromMs() {
        return fromMs;
    }

    public void setFromMs(long fromMs) {
        this.fromMs = fromMs;
    }

    public long getToMs() {
        return toMs;
    }

    public void setToMs(long toMs) {
        this.toMs = toMs;
    }

    public int getBucketMinutes() {
        return bucketMinutes;
    }

    public void setBucketMinutes(int bucketMinutes) {
        this.bucketMinutes = bucketMinutes;
    }

    public long getComputedAtMs() {
        return computedAtMs;
    }

    public void setComputedAtMs(long computedAtMs) {
        this.computedAtMs = computedAtMs;
    }

    public long getNextRefreshMs() {
        return nextRefreshMs;
    }

    public void setNextRefreshMs(long nextRefreshMs) {
        this.nextRefreshMs = nextRefreshMs;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public void setTruncated(boolean truncated) {
        this.truncated = truncated;
    }

    public long getFramesReceived() {
        return framesReceived;
    }

    public void setFramesReceived(long framesReceived) {
        this.framesReceived = framesReceived;
    }

    public long getFramesLost() {
        return framesLost;
    }

    public void setFramesLost(long framesLost) {
        this.framesLost = framesLost;
    }

    public long getFramesTheoretical() {
        return framesTheoretical;
    }

    public void setFramesTheoretical(long framesTheoretical) {
        this.framesTheoretical = framesTheoretical;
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

    public List<CaptureStatsHourResponseItf> getHours() {
        return hours;
    }

    public void setHours(List<CaptureStatsHourResponseItf> hours) {
        this.hours = hours;
    }

    public List<CaptureStatsRadioResponseItf> getRadio() {
        return radio;
    }

    public void setRadio(List<CaptureStatsRadioResponseItf> radio) {
        this.radio = radio;
    }

}
