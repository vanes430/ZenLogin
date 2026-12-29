package com.github.vanes430.zenlogin.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

public final class PasswordHasher {

    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final BCryptPasswordEncoder BCRYPT = new BCryptPasswordEncoder();
    private static final Argon2PasswordEncoder ARGON2 = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    private static volatile String algorithm = "SHA-512";

    private PasswordHasher() {}

    public static void setAlgorithm(String algo) {
        if (algo == null || algo.isBlank()) {
            algorithm = "SHA-512";
            return;
        }
        algorithm = algo.trim().toUpperCase(Locale.ROOT);
    }

    public static String hash(String password) {
        return switch (algorithm) {
            case "BCRYPT" -> BCRYPT.encode(password);
            case "ARGON2", "ARGON2ID" -> ARGON2.encode(password);
            case "SHA-256", "SHA256" -> {
                byte[] salt = new byte[SALT_BYTES];
                RANDOM.nextBytes(salt);
                byte[] digest = digest("SHA-256", salt, password);
                yield "sha256$" + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(digest);
            }
            default -> {
                byte[] salt = new byte[SALT_BYTES];
                RANDOM.nextBytes(salt);
                byte[] digest = digest("SHA-512", salt, password);
                yield Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(digest);
            }
        };
    }

    public static boolean verify(String password, String stored) {
        if (stored == null || stored.isEmpty()) {
            return false;
        }
        if (stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$")) {
            return BCRYPT.matches(password, stored);
        }
        if (stored.startsWith("$argon2")) {
            return ARGON2.matches(password, stored);
        }
        if (stored.startsWith("sha256$")) {
            String rest = stored.substring("sha256$".length());
            int sep = rest.indexOf('$');
            if (sep <= 0) {
                return false;
            }
            byte[] salt = Base64.getDecoder().decode(rest.substring(0, sep));
            byte[] expected = Base64.getDecoder().decode(rest.substring(sep + 1));
            return MessageDigest.isEqual(expected, digest("SHA-256", salt, password));
        }
        int sep = stored.indexOf('$');
        if (sep <= 0) {
            return false;
        }
        byte[] salt = Base64.getDecoder().decode(stored.substring(0, sep));
        byte[] expected = Base64.getDecoder().decode(stored.substring(sep + 1));
        return MessageDigest.isEqual(expected, digest("SHA-512", salt, password));
    }

    private static byte[] digest(String algo, byte[] salt, String password) {
        try {
            MessageDigest md = MessageDigest.getInstance(algo);
            md.update(salt);
            return md.digest(password.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(algo + " unavailable", e);
        }
    }
}
