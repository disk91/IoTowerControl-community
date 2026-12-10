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

import java.util.List;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;

@Tag(name = "Device list", description = "A page of devices")
public class DeviceListResponseItf {

    @ArraySchema(schema = @Schema(implementation = DeviceListElementResponseItf.class), arraySchema = @Schema(description = "Devices of the page", requiredMode = Schema.RequiredMode.REQUIRED))
    protected List<DeviceListElementResponseItf> devices = new ArrayList<>();

    @Schema(
            description = "Page number returned, starting at 0",
            example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int page;

    @Schema(
            description = "Page size used",
            example = "50",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected int size;

    @Schema(
            description = "Total number of entries, all pages included",
            example = "123",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long total;


    // ==========================
    // Getters & Setters

    public List<DeviceListElementResponseItf> getDevices() {
        return devices;
    }

    public void setDevices(List<DeviceListElementResponseItf> devices) {
        this.devices = devices;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

}
