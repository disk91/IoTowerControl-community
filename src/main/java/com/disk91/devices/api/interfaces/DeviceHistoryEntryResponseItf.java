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

import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.DeviceHistory;
import com.disk91.devices.mdb.entities.sub.DeviceHistoryReason;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device history entry", description = "One modification of a device: who, when and why")
public class DeviceHistoryEntryResponseItf {

    @Schema(
            description = "Date of the modification, ms since epoch (UTC)",
            example = "1765370000000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long dateMs;

    @Schema(
            description = "Login of the user who made the modification, or system:<source> for an automatic update",
            example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String updatedBy;

    @Schema(
            description = "True when the modification was made by the requester",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean self;

    @Schema(
            description = "True for an automatic update (network synchronization...), updatedBy is system:<source>",
            example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected boolean system;

    @Schema(
            description = "Reason of the modification",
            example = "DEVICE_UPDATE",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceHistoryReason reason;


    /**
     * Build an entry from a history record, only who / when / why are exposed
     * @param h - history record (snapshot of the device after the change)
     * @param requesterLogin - login of the requester user (owner of the API key for an API key)
     * @return the entry
     */
    public static DeviceHistoryEntryResponseItf build(DeviceHistory h, String requesterLogin) {
        DeviceHistoryEntryResponseItf e = new DeviceHistoryEntryResponseItf();
        e.setDateMs(h.getDateMs());
        e.setReason(( h.getReason() != null ) ? h.getReason() : DeviceHistoryReason.NO_REASON);
        String by = ( h.getUpdatedBy() != null ) ? h.getUpdatedBy() : "";
        e.setUpdatedBy(by);
        e.setSystem(by.startsWith(Device.SYSTEM_UPDATER_PREFIX));
        e.setSelf(!by.isEmpty() && by.equals(requesterLogin));
        return e;
    }

    // ==========================
    // Getters & Setters

    public long getDateMs() {
        return dateMs;
    }

    public void setDateMs(long dateMs) {
        this.dateMs = dateMs;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public boolean isSelf() {
        return self;
    }

    public void setSelf(boolean self) {
        this.self = self;
    }

    public boolean isSystem() {
        return system;
    }

    public void setSystem(boolean system) {
        this.system = system;
    }

    public DeviceHistoryReason getReason() {
        return reason;
    }

    public void setReason(DeviceHistoryReason reason) {
        this.reason = reason;
    }

}
