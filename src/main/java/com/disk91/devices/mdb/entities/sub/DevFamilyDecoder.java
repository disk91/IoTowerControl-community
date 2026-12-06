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
package com.disk91.devices.mdb.entities.sub;

import com.disk91.common.tools.CloneableObject;
import com.disk91.devices.interfaces.DeviceFamilyDecoderType;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Device family decoder", description = "Decoder configuration of a device family")
public class DevFamilyDecoder implements CloneableObject<DevFamilyDecoder> {

    @Schema(
            description = "Decoder type, only 'object' is currently implemented (data decoded upstream and found in the device frame)",
            example = "object",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected DeviceFamilyDecoderType type;

    // === CREATE ===

    /**
     * Factory - Build a decoder configuration
     * @param type - decoder type
     * @return the decoder configuration
     */
    public static DevFamilyDecoder newDecoder(DeviceFamilyDecoderType type) {
        DevFamilyDecoder d = new DevFamilyDecoder();
        d.setType(type);
        return d;
    }

    // === CLONE ===

    /**
     * Clone - produce a copy of this decoder configuration
     * @return a new DevFamilyDecoder instance
     */
    public DevFamilyDecoder clone() {
        DevFamilyDecoder d = new DevFamilyDecoder();
        d.setType(type);
        return d;
    }

    // === GETTER / SETTER ===

    public DeviceFamilyDecoderType getType() {
        return type;
    }

    public void setType(DeviceFamilyDecoderType type) {
        this.type = type;
    }
}
