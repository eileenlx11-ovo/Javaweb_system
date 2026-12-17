package edu.demo.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordUtilTest {
    @Test void hashesAreSaltedAndVerifiable() {
        String encoded = PasswordUtil.hashPassword("example");
        assertTrue(encoded.startsWith("120000:"));
        assertNotEquals(encoded, PasswordUtil.hashPassword("example"));
        assertTrue(PasswordUtil.verifyPassword("example", encoded));
        assertFalse(PasswordUtil.verifyPassword("another", encoded));
        assertFalse(PasswordUtil.verifyPassword("example", "invalid"));
        assertEquals(64, PasswordUtil.digest(PasswordUtil.token()).length());
    }

    @Test void lengthAndWhitespace() {
        for (String mode : new String[]{"dev","prod"}) {
            int min = mode.equals("prod") ? 12 : 6;
            assertFalse(PasswordUtil.validNewPassword("a".repeat(min-1), mode));
            assertTrue(PasswordUtil.validNewPassword("a".repeat(min), mode));
            assertTrue(PasswordUtil.validNewPassword("a".repeat(64), mode));
            assertFalse(PasswordUtil.validNewPassword("a".repeat(65), mode));
            assertFalse(PasswordUtil.validNewPassword(" abcdefghijkl", mode));
            assertFalse(PasswordUtil.validNewPassword("abcdefghijkl ", mode));
        }
    }
}
