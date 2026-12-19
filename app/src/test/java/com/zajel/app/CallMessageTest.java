package com.zajel.app;

import com.zajel.app.domain.CallMessage;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class CallMessageTest {

    @Test
    public void parsesMissedVideoCall() {
        CallMessage call = CallMessage.parse("call:missed:video:0");

        assertNotNull(call);
        assertTrue(call.video);
        assertFalse(call.answered());
        assertEquals("اتصل بك أحمد", call.title(false, "أحمد"));
        assertEquals("اتصلت بـ أحمد", call.title(true, "أحمد"));
    }

    @Test
    public void parsesAnsweredCallWithDuration() {
        CallMessage call = CallMessage.parse("call:ended:voice:125");

        assertNotNull(call);
        assertTrue(call.answered());
        assertEquals("02:05", call.subtitle(true));
        assertEquals("مكالمة صوتية واردة", call.title(false, "أحمد"));
    }

    @Test
    public void ignoresOrdinaryMessages() {
        assertNull(CallMessage.parse("مرحبا"));
        assertNull(CallMessage.parse("call:unknown:voice:0"));
        assertNull(CallMessage.parse("call:ended:audio:0"));
        assertNull(CallMessage.parse("call:ended:voice:abc"));
        assertNull(CallMessage.parse(null));
    }
}
