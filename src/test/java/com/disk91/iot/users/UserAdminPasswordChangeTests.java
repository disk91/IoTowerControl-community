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
package com.disk91.iot.users;

import com.disk91.audit.integration.AuditIntegration;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITRightException;
import com.disk91.users.api.interfaces.UserAdminPasswordChangeBody;
import com.disk91.users.config.UsersConfig;
import com.disk91.users.mdb.entities.User;
import com.disk91.users.services.UserCache;
import com.disk91.users.services.UserCommon;
import com.disk91.users.services.UserCreationService;
import com.disk91.users.services.UserProfileService;
import com.disk91.users.services.UsersRolesCache;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests of the password change of a user by an admin: rights, user state guards (no profile reset),
 * rekeying of the personal data and session closing.
 */
@ExtendWith(MockitoExtension.class)
public class UserAdminPasswordChangeTests {

    private static final String TEST_KEY = "12345678901234561234567890123456";
    private static final String OLD_PASSWORD = "abcd1234";
    private static final String NEW_PASSWORD = "N3w!Passw0rd-x";

    @Mock
    private UserCache userCache;

    @Mock
    private UserCommon userCommon;

    @Mock
    private CommonConfig commonConfig;

    @Mock
    private UsersConfig usersConfig;

    @Mock
    private AuditIntegration auditIntegration;

    @Mock
    private UserCreationService userCreationService;

    @InjectMocks
    private UserProfileService userProfileService;

    private User admin;
    private User johnDoe;

    /**
     * Build a user with a password and encrypted personal data
     */
    private User buildUser(String email, boolean godAdmin) throws Exception {
        User u = new User();
        u.setKeys(TEST_KEY, TEST_KEY);
        u.setEncLogin(email);
        u.changePassword(email, OLD_PASSWORD, true);
        u.setEncEmail(email);
        u.setEncProfileFirstName("first-" + email);
        u.setActive(true);
        u.setLocked(false);
        u.addRole(UsersRolesCache.StandardRoles.ROLE_REGISTERED_USER);
        if ( godAdmin ) u.addRole(UsersRolesCache.StandardRoles.ROLE_GOD_ADMIN);
        u.cleanKeys();
        return u;
    }

    @BeforeEach
    public void setup() throws Exception {
        admin = buildUser("master@foo.bar", true);
        johnDoe = buildUser("john.doe@foo.bar", false);
        lenient().when(commonConfig.getEncryptionKey()).thenReturn(TEST_KEY);
        lenient().when(commonConfig.getApplicationKey()).thenReturn(TEST_KEY);
        lenient().when(usersConfig.getUsersPasswordExpirationDays()).thenReturn(0);
        lenient().when(userCache.getUser(admin.getLogin())).thenReturn(admin);
        lenient().when(userCache.getUser(johnDoe.getLogin())).thenReturn(johnDoe);
        lenient().when(userCreationService.verifyPassword(anyString())).thenReturn(true);
        lenient().when(userCommon.isLegitAccess(admin.getLogin(), johnDoe.getLogin(), true)).thenReturn(true);
    }

    private UserAdminPasswordChangeBody body(String login, String password) {
        UserAdminPasswordChangeBody b = new UserAdminPasswordChangeBody();
        b.setLogin(login);
        b.setPassword(password);
        return b;
    }

    @Test
    public void testAdminChangeRekeysAndClosesSessions() throws Exception {
        String sessionBefore = johnDoe.getSessionSecret();

        userProfileService.adminUserPasswordChange(admin.getLogin(), body(johnDoe.getLogin(), NEW_PASSWORD));

        assertTrue(johnDoe.isRightPassword(NEW_PASSWORD), "new password accepted");
        assertFalse(johnDoe.isRightPassword(OLD_PASSWORD), "old password refused");
        assertNotEquals(sessionBefore, johnDoe.getSessionSecret(), "sessions closed");
        // Personal data are still readable with the new user secret
        johnDoe.setKeys(TEST_KEY, TEST_KEY);
        assertEquals("john.doe@foo.bar", johnDoe.getEncEmail());
        assertEquals("first-john.doe@foo.bar", johnDoe.getEncProfileFirstName());
        johnDoe.cleanKeys();
        verify(userCache).saveUser(johnDoe);
        verify(auditIntegration).auditLog(any(), any(), any(), any(), any());
    }

    @Test
    public void testSelfChangeRefused() throws Exception {
        ITParseException x = assertThrows(ITParseException.class,
                () -> userProfileService.adminUserPasswordChange(admin.getLogin(), body(admin.getLogin(), NEW_PASSWORD)));
        assertEquals("user-profile-pwd-self-change", x.getMessage());
        verify(userCache, never()).saveUser(any());
    }

    @Test
    public void testNoRightRefused() throws Exception {
        when(userCommon.isLegitAccess(johnDoe.getLogin(), admin.getLogin(), true)).thenReturn(false);
        ITRightException x = assertThrows(ITRightException.class,
                () -> userProfileService.adminUserPasswordChange(johnDoe.getLogin(), body(admin.getLogin(), NEW_PASSWORD)));
        assertEquals("user-profile-no-access", x.getMessage());
        assertTrue(admin.isRightPassword(OLD_PASSWORD));
        verify(userCache, never()).saveUser(any());
    }

    @Test
    public void testInvalidPasswordRefused() throws Exception {
        when(userCreationService.verifyPassword("weak")).thenReturn(false);
        ITParseException x = assertThrows(ITParseException.class,
                () -> userProfileService.adminUserPasswordChange(admin.getLogin(), body(johnDoe.getLogin(), "weak")));
        assertEquals("user-profile-password-not-valid", x.getMessage());
        verify(userCache, never()).saveUser(any());
    }

    @Test
    public void testNoPersonalDataRefused() throws Exception {
        // Expired user: the user secret is cleared, a change would reset the whole profile
        johnDoe.clearUserSecret();
        String sessionBefore = johnDoe.getSessionSecret();
        ITParseException x = assertThrows(ITParseException.class,
                () -> userProfileService.adminUserPasswordChange(admin.getLogin(), body(johnDoe.getLogin(), NEW_PASSWORD)));
        assertEquals("user-profile-pwd-no-secret", x.getMessage());
        assertTrue(johnDoe.isRightPassword(OLD_PASSWORD), "password unchanged");
        assertEquals(sessionBefore, johnDoe.getSessionSecret(), "sessions unchanged");
        verify(userCache, never()).saveUser(any());
    }

    @Test
    public void testPurgatoryRefused() throws Exception {
        johnDoe.setDeletionDate(System.currentTimeMillis());
        ITParseException x = assertThrows(ITParseException.class,
                () -> userProfileService.adminUserPasswordChange(admin.getLogin(), body(johnDoe.getLogin(), NEW_PASSWORD)));
        assertEquals("user-profile-pwd-user-deleted", x.getMessage());
        assertTrue(johnDoe.isRightPassword(OLD_PASSWORD), "password unchanged");
        verify(userCache, never()).saveUser(any());
    }

    @Test
    public void testMissingLoginRefused() {
        ITParseException x = assertThrows(ITParseException.class,
                () -> userProfileService.adminUserPasswordChange(admin.getLogin(), body("", NEW_PASSWORD)));
        assertEquals("user-profile-login-invalid", x.getMessage());
    }

    @Test
    public void testSkillI18nSync() throws Exception {
        // API messages copied in the skill must exist with the same text in the module, UI keys used must be defined
        String dir = "doc/modules/users/skills/skill_user_password_change/";
        String module = Files.readString(Path.of("doc/modules/users/i18n.md"));
        String skill = Files.readString(Path.of(dir + "assets/i18n.md"));
        String code = Files.readString(Path.of(dir + "SKILL.md")) + Files.readString(Path.of(dir + "assets/password_change.md"));
        ArrayList<String> errors = new ArrayList<>();

        Matcher m = Pattern.compile("^\"(user-profile-[a-z0-9-]+)\"\\s*:\\s*(\".*\")\\s*,", Pattern.MULTILINE).matcher(skill);
        int count = 0;
        while ( m.find() ) {
            count++;
            Matcher mm = Pattern.compile("^\"" + Pattern.quote(m.group(1)) + "\"\\s*:\\s*(\".*\")\\s*,", Pattern.MULTILINE).matcher(module);
            if ( !mm.find() ) errors.add("missing in module: " + m.group(1));
            else if ( !mm.group(1).equals(m.group(2)) ) errors.add("different text: " + m.group(1));
        }
        m = Pattern.compile("(user-ui-pwd-[a-z0-9-]*[a-z0-9])").matcher(code);
        while ( m.find() ) {
            if ( !Pattern.compile("^\"" + Pattern.quote(m.group(1)) + "\"\\s*:", Pattern.MULTILINE).matcher(skill).find()
                    && !errors.contains("missing ui key: " + m.group(1)) ) errors.add("missing ui key: " + m.group(1));
        }
        assertTrue(count >= 9, "skill API messages not found");
        assertTrue(errors.isEmpty(), "skill i18n errors: " + errors);
    }
}
