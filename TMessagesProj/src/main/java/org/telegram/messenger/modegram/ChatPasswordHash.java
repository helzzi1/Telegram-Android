package org.telegram.messenger.modegram;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Versioned salted password verifier; does not encrypt Telegram's message database. */
public final class ChatPasswordHash {
    // PBKDF2-HMAC-SHA1 is available on all supported Android versions (API 23+).
    // Derivation must run on a worker thread, never in a view or broadcast receiver.
    private static final int ITERATIONS = 310_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private ChatPasswordHash() { }

    public static String create(char[] password) throws GeneralSecurityException {
        if (password == null || password.length < 4 || password.length > 128) {
            throw new IllegalArgumentException("Password length must be between 4 and 128 characters");
        }
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] hash = derive(password, salt, ITERATIONS);
        try {
            return "1:" + ITERATIONS + ":" + hex(salt) + ":" + hex(hash);
        } finally {
            Arrays.fill(hash, (byte) 0);
            Arrays.fill(salt, (byte) 0);
        }
    }

    /** Malformed or unsupported records always reject the password. */
    public static boolean verify(char[] password, String encoded) {
        if (password == null || password.length < 4 || password.length > 128 || encoded == null || encoded.length() > 256) return false;
        byte[] salt = null;
        byte[] expected = null;
        byte[] actual = null;
        try {
            String[] parts = encoded.split(":", -1);
            if (parts.length != 4 || !"1".equals(parts[0])) return false;
            int iterations = Integer.parseInt(parts[1]);
            // Bound untrusted data to prevent malformed records from hanging a device.
            if (iterations != ITERATIONS) return false;
            salt = unhex(parts[2], SALT_BYTES);
            expected = unhex(parts[3], HASH_BYTES);
            if (salt == null || expected == null) return false;
            actual = derive(password, salt, iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        } finally {
            if (salt != null) Arrays.fill(salt, (byte) 0);
            if (expected != null) Arrays.fill(expected, (byte) 0);
            if (actual != null) Arrays.fill(actual, (byte) 0);
        }
    }

    private static byte[] derive(char[] password, byte[] salt, int iterations) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, HASH_BYTES * 8);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static String hex(byte[] bytes) {
        char[] result = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            result[i * 2] = HEX[(bytes[i] & 255) >>> 4];
            result[i * 2 + 1] = HEX[bytes[i] & 15];
        }
        return new String(result);
    }

    private static byte[] unhex(String value, int size) {
        if (value.length() != size * 2) return null;
        byte[] result = new byte[size];
        for (int i = 0; i < size; i++) {
            int hi = Character.digit(value.charAt(i * 2), 16);
            int lo = Character.digit(value.charAt(i * 2 + 1), 16);
            if (hi < 0 || lo < 0) return null;
            result[i] = (byte) ((hi << 4) | lo);
        }
        return result;
    }
}
