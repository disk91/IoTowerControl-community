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
package com.disk91.devices.config;

public class ActionCatalog {
    public enum Actions {
        AUDIT_FAMILY_CREATION,
        AUDIT_FAMILY_UPDATE,
        AUDIT_FAMILY_DELETE,
        AUDIT_DEVICE_UPDATE,
        AUDIT_DEVICE_GROUPS,
        AUDIT_DEVICE_PUBLICID,
        AUDIT_DEVICE_DELETE,

        UNKNOWN
    }

    /**
     * Get the audit action name associated to an action
     * @param action - the action
     * @return the action name used in the audit logs
     */
    public static String getActionName(Actions action) {
        switch (action) {
            case AUDIT_FAMILY_CREATION:
                return "devices-family-created";
            case AUDIT_FAMILY_UPDATE:
                return "devices-family-updated";
            case AUDIT_FAMILY_DELETE:
                return "devices-family-deleted";
            case AUDIT_DEVICE_UPDATE:
                return "devices-device-updated";
            case AUDIT_DEVICE_GROUPS:
                return "devices-device-groups-changed";
            case AUDIT_DEVICE_PUBLICID:
                return "devices-device-publicid-generated";
            case AUDIT_DEVICE_DELETE:
                return "devices-device-deleted";

            case UNKNOWN:
            default:
                return "unknown";
        }
    }
}
