package com.potential.pos.data.backup;

import java.security.GeneralSecurityException;

/**
 * The GCM authentication tag did not verify. This means either the passphrase is wrong or the
 * file is corrupted — the two are cryptographically indistinguishable — but a wrong passphrase
 * is by far the more common cause, so that's what the message leads with.
 */
public class BackupWrongPassphraseException extends GeneralSecurityException {

    public BackupWrongPassphraseException(String message, Throwable cause) {
        super(message, cause);
    }
}
