package com.potential.pos;

import android.app.Application;
import android.util.Log;

import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.SettingRepository;

public class PotentialApp extends Application {

    private static final String TAG = "PotentialDb";

    @Override
    public void onCreate() {
        super.onCreate();
        if (BuildConfig.DEBUG) {
            runDatabaseCheck();
        }
    }

    /**
     * TEMPORARY — proves the encrypted Room database is wired up correctly.
     * Writes a setting, reads it back, and logs the round trip plus the
     * on-disk file path so it can be inspected with `adb shell run-as`.
     * Remove this method and the call to it once confirmed.
     */
    private void runDatabaseCheck() {
        Log.d(TAG, "Database file: "
                + getDatabasePath(PotentialDatabase.DB_NAME).getAbsolutePath());

        SettingRepository repository = new SettingRepository(this);
        String probeKey = "debug_encryption_check";
        String probeValue = "ok-" + System.currentTimeMillis();

        repository.upsert(probeKey, probeValue,
                unused -> repository.get(probeKey,
                        result -> Log.d(TAG, "Round-trip read: "
                                + (result != null ? result.value : "null")),
                        error -> Log.e(TAG, "Debug read failed", error)),
                error -> Log.e(TAG, "Debug write failed", error));
    }
}
