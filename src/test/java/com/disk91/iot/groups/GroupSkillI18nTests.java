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
package com.disk91.iot.groups;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verify the group management front-end skill stays in sync with the group module translations and with the
 * UI keys used in its code examples.
 */
public class GroupSkillI18nTests {

    private static final String SKILL = "doc/modules/groups/skills/skill_group_management/";

    @Test
    public void testSkillI18nSync() throws Exception {
        String module = Files.readString(Path.of("doc/modules/groups/i18n.md"));
        String skill = Files.readString(Path.of(SKILL + "assets/i18n.md"));
        String code = Files.readString(Path.of(SKILL + "assets/group_management.md"))
                + Files.readString(Path.of(SKILL + "SKILL.md"));
        ArrayList<String> missing = new ArrayList<>();

        // Every key of the group module must be in the skill copy
        Matcher m = Pattern.compile("^\"([a-z0-9-]+)\"\\s*:", Pattern.MULTILINE).matcher(module);
        int count = 0;
        while ( m.find() ) {
            count++;
            if ( !hasKey(skill, m.group(1)) ) missing.add(m.group(1));
        }

        // Every UI key referenced by the skill must be translated (dynamic scope keys excluded)
        m = Pattern.compile("(groups-ui-[a-z0-9-]*[a-z0-9])").matcher(code);
        while ( m.find() ) {
            String k = m.group(1);
            if ( k.equals("groups-ui-scope") ) continue;
            if ( !hasKey(skill, k) && !missing.contains(k) ) missing.add(k);
        }
        for ( String scope : new String[]{"personal", "shared", "public"} ) {
            if ( !hasKey(skill, "groups-ui-scope-" + scope) ) missing.add("groups-ui-scope-" + scope);
        }

        assertTrue(count > 20, "group module i18n keys not found");
        assertTrue(missing.isEmpty(), "missing skill i18n entries: " + missing);
    }

    /**
     * Search a translation key at the beginning of a line
     * @param content - i18n file content
     * @param key - the key
     * @return true when the key is defined
     */
    private boolean hasKey(String content, String key) {
        return Pattern.compile("^\"" + Pattern.quote(key) + "\"\\s*:", Pattern.MULTILINE).matcher(content).find();
    }
}
