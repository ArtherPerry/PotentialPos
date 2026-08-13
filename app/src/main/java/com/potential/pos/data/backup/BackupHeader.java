package com.potential.pos.data.backup;

/**
 * Always readable without a passphrase, encrypted or not — see {@link BackupFormat}. This is
 * what lets restore show the owner what a file is before asking them for anything.
 */
public final class BackupHeader {

    public final int formatVersion;
    public final boolean encrypted;
    public final String appVersionName;
    public final int appVersionCode;
    public final int schemaVersion;
    public final long createdAtEpochMillis;

    public BackupHeader(int formatVersion, boolean encrypted, String appVersionName,
                         int appVersionCode, int schemaVersion, long createdAtEpochMillis) {
        this.formatVersion = formatVersion;
        this.encrypted = encrypted;
        this.appVersionName = appVersionName;
        this.appVersionCode = appVersionCode;
        this.schemaVersion = schemaVersion;
        this.createdAtEpochMillis = createdAtEpochMillis;
    }
}
