package com.potential.pos.data;

/**
 * Thrown when the AndroidKeyStore key that wraps the database passphrase
 * has been permanently invalidated (e.g. by a change to the device's
 * screen lock). The wrapped passphrase can never be recovered; the
 * existing encrypted database is unreadable. The caller decides how to
 * surface this — it must not be treated as a reason to generate a fresh
 * passphrase, which would silently orphan the existing database file.
 */
public final class DatabaseKeyInvalidatedException extends DatabaseKeyException {

    public DatabaseKeyInvalidatedException(String message, Throwable cause) {
        super(message, cause);
    }
}
