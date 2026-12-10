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

package com.disk91.devices.interfaces;

import com.disk91.users.services.UsersRolesCache;

/**
 * Device roles a user can have on a group (directly, through a parent group or an ACL)
 * - READ: display the device information
 * - WRITE: load data for the device, read the hidden attributes, no configuration change
 * - ADMIN: create devices and modify their technical configuration
 * - CONFIG: send functional configuration change requests to the device
 * Any of these roles gives the read access to the device.
 */
public enum DeviceRole {
    READ(UsersRolesCache.StandardRoles.ROLE_DEVICE_READ),
    WRITE(UsersRolesCache.StandardRoles.ROLE_DEVICE_WRITE),
    ADMIN(UsersRolesCache.StandardRoles.ROLE_DEVICE_ADMIN),
    CONFIG(UsersRolesCache.StandardRoles.ROLE_DEVICE_CONFIG);

    private final UsersRolesCache.StandardRoles role;

    DeviceRole(UsersRolesCache.StandardRoles role) {
        this.role = role;
    }

    /**
     * Get the platform role name (ROLE_DEVICE_READ...)
     * @return the role name
     */
    public String getRoleName() {
        return role.getRoleName();
    }

    /**
     * Get the device role corresponding to a platform role name
     * @param roleName - platform role name
     * @return the device role, null when the role is not a device role
     */
    public static DeviceRole fromRoleName(String roleName) {
        if ( roleName == null ) return null;
        for ( DeviceRole r : values() ) {
            if ( r.getRoleName().equals(roleName) ) return r;
        }
        return null;
    }
}
