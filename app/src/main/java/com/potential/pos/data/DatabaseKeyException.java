package com.potential.pos.data;

/**
 * Thrown when the SQLCipher database passphrase cannot be created or
 * recovered. Callers must not respond by silently regenerating the
 * passphrase — that would make an existing encrypted database permanently
 * unreadable. See {@link DatabaseKeyInvalidatedException} for the specific
 * case where the wrapping key itself is gone.
 */
public class DatabaseKeyException extends Exception {

    public DatabaseKeyException(String message, Throwable cause) {
        super(message, cause);
    }
}
