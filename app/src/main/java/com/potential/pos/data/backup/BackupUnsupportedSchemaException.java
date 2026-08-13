package com.potential.pos.data.backup;

/**
 * The backup's schema version is older than this app's. Restoring it would need forward
 * migrations for our own JSON envelope, not Room's SQLite migrations — Room's migrate old
 * database file, but a backup is decoded JSON, so there's nothing for them to run against.
 * Schema version 5 is the only version this app has ever shipped, so no older backup can exist
 * yet; this exists so a genuinely older file is refused honestly rather than silently mishandled,
 * instead of pretending to support a migration path that has never been built or exercised.
 */
public class BackupUnsupportedSchemaException extends Exception {

    public final int backupSchemaVersion;
    public final int currentSchemaVersion;

    public BackupUnsupportedSchemaException(int backupSchemaVersion, int currentSchemaVersion) {
        super("Backup schema version " + backupSchemaVersion + " is older than this app's ("
                + currentSchemaVersion + ") and restoring older backups isn't supported yet");
        this.backupSchemaVersion = backupSchemaVersion;
        this.currentSchemaVersion = currentSchemaVersion;
    }
}
