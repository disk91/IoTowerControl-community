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

@Tag(name = "Device real time frame", description = "One frame of a device sent on the real time stream")
public class CaptureLiveFrameResponseItf {

    @Schema(
            description = "Technical id of the stored frame, unique, to ignore a frame already displayed",
            example = "6b1af08b87c5ad6b63dcaff9",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String id;

    @Schema(
            description = "Reception time by the platform, ms since epoch",
            example = "1796590920000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long rxTimestampMs;

    @Schema(
            description = "Reception time given by the network, ms since epoch, 0 when unknown",
            example = "1796590919850",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long nwkTimestamp;

    @Schema(
            description = "Size of the payload in bytes, -1 when unknown",
            example = "12",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int payloadSize;

    @Schema(
            description = "Status of the frame given by the network (NWK_STATUS_SUCCESS, NWK_STATUS_FAILURE)",
            example = "NWK_STATUS_SUCCESS",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String nwkStatus;

    @Schema(
            description = "Status of the frame in the platform (CAP_STATUS_SUCCESS, CAP_STATUS_PARTIAL, CAP_STATUS_FAILURE, CAP_STATUS_REJECTED)",
            example = "CAP_STATUS_SUCCESS",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected String status;

    @Schema(
            description = "Uplink frame counter, null when not available",
            example = "153",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer frameCounter;

    @Schema(
            description = "Frame port, null when not available",
            example = "2",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer framePort;

    @Schema(
            description = "Number of network stations that received the frame",
            example = "3",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int stations;

    @Schema(
            description = "RSSI in dBm of the station with the highest SNR, null without station",
            example = "-97",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Integer rssi;

    @Schema(
            description = "SNR in dB of the station with the highest SNR, null without station",
            example = "7.5",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED
    )
    protected Double snr;


    // ==========================
    // Getters & Setters

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public long getRxTimestampMs() {
        return rxTimestampMs;
    }

    public void setRxTimestampMs(long rxTimestampMs) {
        this.rxTimestampMs = rxTimestampMs;
    }

    public long getNwkTimestamp() {
        return nwkTimestamp;
    }

    public void setNwkTimestamp(long nwkTimestamp) {
        this.nwkTimestamp = nwkTimestamp;
    }

    public int getPayloadSize() {
        return payloadSize;
    }

    public void setPayloadSize(int payloadSize) {
        this.payloadSize = payloadSize;
    }

    public String getNwkStatus() {
        return nwkStatus;
    }

    public void setNwkStatus(String nwkStatus) {
        this.nwkStatus = nwkStatus;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getFrameCounter() {
        return frameCounter;
    }

    public void setFrameCounter(Integer frameCounter) {
        this.frameCounter = frameCounter;
    }

    public Integer getFramePort() {
        return framePort;
    }

    public void setFramePort(Integer framePort) {
        this.framePort = framePort;
    }

    public int getStations() {
        return stations;
    }

    public void setStations(int stations) {
        this.stations = stations;
    }

    public Integer getRssi() {
        return rssi;
    }

    public void setRssi(Integer rssi) {
        this.rssi = rssi;
    }

    public Double getSnr() {
        return snr;
    }

    public void setSnr(Double snr) {
        this.snr = snr;
    }

}
