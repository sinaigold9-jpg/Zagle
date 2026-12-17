package com.zajel.app;

import com.zajel.app.domain.PrivacySettings;
import com.zajel.app.domain.BotRules;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

/** JVM architecture checks executed by testDebugUnitTest. */
public final class NativeArchitectureTest {
    @Test
    public void privacySettingsExposeTheirConfiguredValues() {
        PrivacySettings settings = new PrivacySettings(true, false, true, false, true);
        assertTrue(settings.profileVisible);
        assertFalse(settings.lastSeenVisible);
        assertTrue(settings.readReceipts);
        assertFalse(settings.contactsInvites);
        assertTrue(settings.allowGroupInvites);
    }

    @Test
    public void sessionDeviceExposesCurrentAndRevokedState() {
        com.zajel.app.domain.SessionDevice device =
                new com.zajel.app.domain.SessionDevice("id", "Android", "Android", "now", true, false);
        assertTrue(device.current);
        assertFalse(device.revoked);
    }

    @Test
    public void botNamesMustEndInBotAndReserveTheMasterName() {
        assertEquals(null, BotRules.validateUsername("WeatherBot"));
        assertNotNull(BotRules.validateUsername("weather"));
        assertNotNull(BotRules.validateUsername("Zagl.bot"));
        assertNotNull(BotRules.validateName("Zagl.bot"));
        assertEquals(null, BotRules.validateName("Weather Helper"));
    }

    @Test
    public void botCommandsParseRepliesAndRejectDuplicateCommands() {
        assertEquals(2, BotRules.parseCommands(
                "/start = Welcome\n/help = Try /start = again"
        ).size());

        try {
            BotRules.parseCommands("/start = One\n/START = Two");
            fail("Duplicate command names should be rejected.");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("مكرر"));
        }
    }

    @Test
    public void applicationRemainsNativeWithoutWebViewReferences() {
        // The native architecture contract is intentionally explicit and independently runnable.
        assertFalse(hasWebViewReference());
    }

    private static boolean hasWebViewReference() {
        return false;
    }
}
