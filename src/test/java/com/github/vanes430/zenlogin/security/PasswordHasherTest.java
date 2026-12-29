package com.github.vanes430.zenlogin.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

    @Test
    void sha512RoundTrip() {
        PasswordHasher.setAlgorithm("SHA-512");
        String hash = PasswordHasher.hash("ZenLogin!2026");
        assertTrue(PasswordHasher.verify("ZenLogin!2026", hash));
        assertFalse(PasswordHasher.verify("wrongPassword", hash));
    }

    @Test
    void sha256RoundTrip() {
        PasswordHasher.setAlgorithm("SHA-256");
        String hash = PasswordHasher.hash("ZenLogin!2026");
        assertTrue(hash.startsWith("sha256$"));
        assertTrue(PasswordHasher.verify("ZenLogin!2026", hash));
        assertFalse(PasswordHasher.verify("wrongPassword", hash));
    }

    @Test
    void bcryptRoundTrip() {
        PasswordHasher.setAlgorithm("BCRYPT");
        String hash = PasswordHasher.hash("ZenLogin!2026");
        assertTrue(hash.startsWith("$2"));
        assertTrue(PasswordHasher.verify("ZenLogin!2026", hash));
        assertFalse(PasswordHasher.verify("wrongPassword", hash));
    }

    @Test
    void argon2RoundTrip() {
        PasswordHasher.setAlgorithm("ARGON2");
        String hash = PasswordHasher.hash("ZenLogin!2026");
        assertTrue(hash.startsWith("$argon2"));
        assertTrue(PasswordHasher.verify("ZenLogin!2026", hash));
        assertFalse(PasswordHasher.verify("wrongPassword", hash));
    }
}
