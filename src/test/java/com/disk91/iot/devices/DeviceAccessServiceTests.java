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
package com.disk91.iot.devices;

import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.devices.interfaces.DeviceRole;
import com.disk91.devices.mdb.entities.Device;
import com.disk91.devices.mdb.entities.sub.DevGroupAssociated;
import com.disk91.devices.services.DeviceAccessService;
import com.disk91.groups.services.GroupsServices;
import com.disk91.groups.tools.GroupsHierarchySimplified;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UserGroupRolesService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * The device rights always rely on the users module: every decision is a call to UserCommon.getUserWithRolesAndGroups,
 * the groups to verify come from UserGroupRolesService.getAvailableGroups.
 */
@ExtendWith(MockitoExtension.class)
public class DeviceAccessServiceTests {

    private static final String LOGIN = "user-login";

    @Mock
    private UserCommon userCommon;

    @Mock
    private UserGroupRolesService userGroupRolesService;

    @Mock
    private GroupsServices groupsServices;

    @InjectMocks
    private DeviceAccessService deviceAccessService;

    // The users module grants the role on the group, refuses everything else
    private void grant(String role, String group) throws Exception {
        lenient().when(userCommon.getUserWithRolesAndGroups(eq(LOGIN), eq(role), isNull(), eq(group), eq(true))).thenReturn(new User());
    }

    private void refuseByDefault() throws Exception {
        lenient().when(userCommon.getUserWithRolesAndGroups(anyString(), any(), any(), anyString(), anyBoolean()))
                .thenThrow(new ITRightException("user-rights-role-not-found-in-apikey"));
    }

    private static GroupsHierarchySimplified node(String id, GroupsHierarchySimplified... children) {
        GroupsHierarchySimplified n = new GroupsHierarchySimplified();
        n.setShortId(id);
        n.setChildren(new ArrayList<>(List.of(children)));
        return n;
    }

    @Test
    public void testRolesOnGroupDecidedByUsersModule() throws Exception {
        refuseByDefault();
        grant(DeviceRole.READ.getRoleName(), "g1");
        grant(DeviceRole.ADMIN.getRoleName(), "g1");

        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(LOGIN, false);
        assertEquals(EnumSet.of(DeviceRole.READ, DeviceRole.ADMIN), deviceAccessService.getRolesOnGroup(access, "g1"));
        assertTrue(deviceAccessService.getRolesOnGroup(access, "g2").isEmpty());
        // Memorized during the request: one call per role and group
        deviceAccessService.getRolesOnGroup(access, "g1");
        verify(userCommon, times(DeviceRole.values().length))
                .getUserWithRolesAndGroups(eq(LOGIN), anyString(), isNull(), eq("g1"), eq(true));
    }

    @Test
    public void testDeviceRolesUnionOfGroups() throws Exception {
        refuseByDefault();
        grant(DeviceRole.READ.getRoleName(), "g1");
        grant(DeviceRole.WRITE.getRoleName(), "g2");
        Device d = Device.newDevice("owner");
        DevGroupAssociated a = new DevGroupAssociated();
        a.setGroupId("g1");
        DevGroupAssociated b = new DevGroupAssociated();
        b.setGroupId("g2");
        d.setAssociatedGroups(new ArrayList<>(List.of(a, b)));
        assertEquals(EnumSet.of(DeviceRole.READ, DeviceRole.WRITE), deviceAccessService.getDeviceRoles(LOGIN, false, d));
        assertEquals(EnumSet.allOf(DeviceRole.class), deviceAccessService.getDeviceRoles(LOGIN, true, d), "god admin");
    }

    @Test
    public void testGroupVisibilityWithoutRole() throws Exception {
        refuseByDefault();
        lenient().when(userCommon.getUserWithRolesAndGroups(eq(LOGIN), isNull(), isNull(), eq("member"), eq(true))).thenReturn(new User());
        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(LOGIN, false);
        assertTrue(deviceAccessService.isGroupVisible(access, "member"));
        assertFalse(deviceAccessService.isGroupVisible(access, "foreign"));
    }

    @Test
    public void testAccessibleGroupsFilteredByUsersModule() throws Exception {
        refuseByDefault();
        // Groups available: root and two sub-groups; the users module only grants a device role on root and sub1
        when(userGroupRolesService.getAvailableGroups(LOGIN, true, true, true))
                .thenReturn(List.of(node("root", node("sub1"), node("sub2"))));
        grant(DeviceRole.READ.getRoleName(), "root");
        grant(DeviceRole.CONFIG.getRoleName(), "sub1");

        DeviceAccessService.UserDeviceAccess access = deviceAccessService.getUserAccess(LOGIN, false);
        assertEquals(Set.of("root", "sub1"), deviceAccessService.getAccessibleGroups(access));
        assertTrue(deviceAccessService.getAccessibleGroups(deviceAccessService.getUserAccess(LOGIN, true)).isEmpty(),
                "god admin: no restriction");
    }
}
