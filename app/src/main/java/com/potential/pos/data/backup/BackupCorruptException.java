package com.potential.pos.data.backup;

import java.io.IOException;

/**
 * The file is not a Potential POS backup, or is truncated/malformed enough that it cannot be
 * parsed. Covers a bad magic value, an insane length prefix, a stream that ends early, and
 * JSON that doesn't decode — restore must reject all of these the same way: cleanly, without
 * touching the existing database.
 */
public class BackupCorruptException extends IOException {

    public BackupCorruptException(String message) {
        super(message);
    }

    public BackupCorruptException(String message, Throwable cause) {
        super(message, cause);
    }
}
