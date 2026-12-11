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
package com.disk91.data.api.interfaces;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.LinkedHashMap;
import java.util.Map;

@Tag(name = "Data row", description = "Values of several fields sharing the same timestamp (grouped query)")
public class DataRowResponseItf {

    @Schema(
            description = "Timestamp shared by the values (ms since epoch, UTC)",
            example = "1796904410000",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected long t;

    @Schema(
            description = "Values by field name, a field without value at this timestamp is absent",
            example = "{\"temperature\": 21.5, \"humidity\": 48}",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected Map<String, Object> v = new LinkedHashMap<>();

    public DataRowResponseItf() {}

    public DataRowResponseItf(long t) {
        this.t = t;
    }

    // ==========================
    // Getters & Setters

    public long getT() {
        return t;
    }

    public void setT(long t) {
        this.t = t;
    }

    public Map<String, Object> getV() {
        return v;
    }

    public void setV(Map<String, Object> v) {
        this.v = v;
    }
}
