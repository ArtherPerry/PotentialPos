package com.potential.pos.data.backup;

/**
 * The backup's schema version is newer than this app understands. Restoring it would mean
 * guessing at columns or tables this version of the app has never heard of — there is no safe
 * way to downgrade, so this is refused rather than attempted.
 */
public class BackupNewerSchemaException extends Exception {

    public final int backupSchemaVersion;
    public final int currentSchemaVersion;

    public BackupNewerSchemaException(int backupSchemaVersion, int currentSchemaVersion) {
        super("Backup schema version " + backupSchemaVersion
                + " is newer than this app supports (" + currentSchemaVersion + ")");
        this.backupSchemaVersion = backupSchemaVersion;
        this.currentSchemaVersion = currentSchemaVersion;
    }
}
