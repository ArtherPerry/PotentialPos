package com.potential.pos.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * When the owner last made a backup, and how large it was — shown on the backup screen. Lives in
 * plain {@link SharedPreferences}, outside Room, on purpose: a restore replaces the entire
 * database, and this record needs to survive that (and, more importantly, needs to still be
 * readable to explain what just happened) rather than being wiped along with everything else.
 */
public final class BackupHistory {

    private static final String PREFS = "backup";
    private static final String KEY_LAST_AT = "last_backup_at";
    private static final String KEY_LAST_SIZE = "last_backup_size_bytes";

    private BackupHistory() {
    }

    public static void recordBackup(Context context, long atEpochMillis, long sizeBytes) {
        prefs(context).edit()
                .putLong(KEY_LAST_AT, atEpochMillis)
                .putLong(KEY_LAST_SIZE, sizeBytes)
                .apply();
    }

    /** 0 if no backup has ever been made on this device. */
    public static long lastBackupAtEpochMillis(Context context) {
        return prefs(context).getLong(KEY_LAST_AT, 0L);
    }

    public static long lastBackupSizeBytes(Context context) {
        return prefs(context).getLong(KEY_LAST_SIZE, 0L);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
