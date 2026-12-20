package com.zajel.app;

import com.zajel.app.domain.ProfileIdentity;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ProfileIdentityTest {

    @Test
    public void missingTargetMeansOwnProfile() {
        assertTrue(ProfileIdentity.isOwnProfile("user-1", ""));
    }

    @Test
    public void matchingStableIdsMeansOwnProfile() {
        assertTrue(ProfileIdentity.isOwnProfile(" user-1 ", "user-1"));
    }

    @Test
    public void differentStableIdsMeansOtherProfile() {
        assertFalse(ProfileIdentity.isOwnProfile("user-1", "user-2"));
    }

    @Test
    public void currentUserMustBePresentForTargetMatch() {
        assertFalse(ProfileIdentity.isOwnProfile("", "user-2"));
    }
}
