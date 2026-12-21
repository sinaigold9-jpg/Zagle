package com.zajel.app;

import com.zajel.app.domain.Profile;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class ProfileAdditionalDetailsTest {

    @Test
    public void copiesAdditionalContactListsAndKeepsBirthDate() {
        List<String> emails = new ArrayList<>(
                Arrays.asList(" first@example.com ", "second@example.com"));
        List<String> phones = new ArrayList<>(
                Arrays.asList("+201001234567"));

        Profile profile = new Profile(
                "user-1",
                "user",
                "User",
                "",
                "",
                "",
                emails,
                phones,
                "2000-05-04",
                "");

        emails.clear();
        phones.add("+201001234568");

        assertEquals(
                Arrays.asList("first@example.com", "second@example.com"),
                profile.additionalEmails);
        assertEquals(
                Arrays.asList("+201001234567"),
                profile.additionalPhones);
        assertEquals("2000-05-04", profile.birthDate);
    }

    @Test
    public void emptyProfileHasNoAdditionalContactsOrBirthDate() {
        Profile profile = new Profile("user-1", "user", "User", "");

        assertTrue(profile.additionalEmails.isEmpty());
        assertTrue(profile.additionalPhones.isEmpty());
        assertTrue(profile.birthDate.isEmpty());
    }
}
