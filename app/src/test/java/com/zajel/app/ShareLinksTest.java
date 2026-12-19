package com.zajel.app;

import com.zajel.app.core.ShareLinks;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public final class ShareLinksTest {

    private static final String ID =
            "123e4567-e89b-12d3-a456-426614174000";

    @Test
    public void buildsAndParsesGroupLinks() {
        String link = ShareLinks.build(ShareLinks.Kind.GROUP, ID);

        assertEquals("https://zagle.pages.dev/g/" + ID, link);

        ShareLinks.Target target = ShareLinks.parse(link);

        assertNotNull(target);
        assertEquals(ShareLinks.Kind.GROUP, target.kind);
        assertEquals(ID, target.id);
    }

    @Test
    public void parsesBotUsernamesIncludingMasterBot() {
        assertNotNull(ShareLinks.parse("https://zagle.pages.dev/b/weatherbot"));
        assertNotNull(ShareLinks.parse("https://zagle.pages.dev/b/Zagl.bot"));
        assertNull(ShareLinks.parse("https://zagle.pages.dev/b/weather"));
    }

    @Test
    public void rejectsForeignHostsAndBadPaths() {
        assertNull(ShareLinks.parse("https://evil.example/g/" + ID));
        assertNull(ShareLinks.parse("http://zagle.pages.dev/g/" + ID));
        assertNull(ShareLinks.parse("https://zagle.pages.dev/x/" + ID));
        assertNull(ShareLinks.parse("https://zagle.pages.dev/g/not-an-id"));
        assertNull(ShareLinks.parse("https://zagle.pages.dev/g/" + ID + "/extra"));
        assertNull(ShareLinks.parse("https://user@zagle.pages.dev/g/" + ID));
        assertNull(ShareLinks.parse(null));
    }

    @Test
    public void refusesToBuildFromInvalidIds() {
        assertNull(ShareLinks.build(ShareLinks.Kind.POST, "123"));
        assertNull(ShareLinks.build(ShareLinks.Kind.BOT, "../x"));
    }

    @Test
    public void buildsAndParsesUserLinks() {
        String link = ShareLinks.buildUser("@mohamed_123");

        assertEquals("https://zagle.pages.dev/u/mohamed_123", link);
        assertEquals("mohamed_123", ShareLinks.parseUser(link));
    }

    @Test
    public void rejectsBadUserLinks() {
        assertNull(ShareLinks.buildUser(""));
        assertNull(ShareLinks.buildUser("ab"));
        assertNull(ShareLinks.buildUser("../x"));
        assertNull(ShareLinks.parseUser("https://evil.example/u/mohamed"));
        assertNull(ShareLinks.parseUser("https://zagle.pages.dev/g/" + ID));
        assertNull(ShareLinks.parseUser("https://zagle.pages.dev/u/a b"));
        // روابط المستخدمين لا تُفسَّر كروابط مجموعات.
        assertNull(ShareLinks.parse("https://zagle.pages.dev/u/mohamed"));
    }
}
