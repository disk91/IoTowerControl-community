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
package com.disk91.contacts.config;

public class PrivActionCatalog {
    public enum Actions {
        CONTACTS_CREATION,
        CONTACTS_UPDATE,
        CONTACTS_OWNER_DELETION,
        CONTACTS_ADMIN_PARTIAL_DELETION,
        CONTACTS_ADMIN_FULL_DELETION,

        UNKNOWN
    }

    public static String getActionName(Actions action) {
        switch (action) {
            case CONTACTS_CREATION:
                return "contacts-creation";
            case CONTACTS_UPDATE:
                return "contacts-update";
            case CONTACTS_OWNER_DELETION:
                return "contacts-owner-deletion";
            case CONTACTS_ADMIN_PARTIAL_DELETION:
                return "contacts-admin-partial-deletion";
            case CONTACTS_ADMIN_FULL_DELETION:
                return "contacts-admin-full-deletion";
            case UNKNOWN:
            default:
                return "unknown";
        }
    }
}
