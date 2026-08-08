package com.potential.pos.data.security;

import android.util.Base64;

import androidx.annotation.NonNull;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * PBKDF2WithHmacSHA256 password hashing. See DESIGN.md section 5.2.
 *
 * <p>Passwords are taken as {@code char[]}, not {@code String}, so the caller
 * can wipe them immediately after use instead of leaving a copy on the heap
 * for the garbage collector's convenience. Nothing here ever stores or logs
 * a plaintext password.
 */
public final class PasswordHasher {

    public static final int MIN_PASSWORD_LENGTH = 8;

    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int ITERATIONS = 120_000;
    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_LENGTH_BYTES = 16;

    private PasswordHasher() {
    }

    public static final class Hash {
        @NonNull public final String hash;
        @NonNull public final String salt;

        Hash(@NonNull String hash, @NonNull String salt) {
            this.hash = hash;
            this.salt = salt;
        }
    }

    /** Hashes a new password under a fresh random salt. */
    @NonNull
    public static Hash hash(@NonNull char[] password) {
        if (password.length < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        byte[] salt = new byte[SALT_LENGTH_BYTES];
        new SecureRandom().nextBytes(salt);
        byte[] derived = pbkdf2(password, salt);
        try {
            return new Hash(
                    Base64.encodeToString(derived, Base64.NO_WRAP),
                    Base64.encodeToString(salt, Base64.NO_WRAP));
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    /** Constant-time check of a password against a stored hash/salt pair. */
    public static boolean matches(@NonNull char[] password, @NonNull String storedHashB64,
                                   @NonNull String storedSaltB64) {
        byte[] salt = Base64.decode(storedSaltB64, Base64.NO_WRAP);
        byte[] stored = Base64.decode(storedHashB64, Base64.NO_WRAP);
        byte[] derived = pbkdf2(password, salt);
        try {
            return MessageDigest.isEqual(derived, stored);
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    private static byte[] pbkdf2(char[] password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_LENGTH_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(ALGORITHM);
            return factory.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(ALGORITHM + " not available", e);
        } finally {
            spec.clearPassword();
        }
    }
}
