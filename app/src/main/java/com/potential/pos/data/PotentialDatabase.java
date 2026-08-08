package com.potential.pos.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.potential.pos.data.dao.SettingDao;
import com.potential.pos.data.entity.SettingEntity;

import net.sqlcipher.database.SQLiteDatabase;
import net.sqlcipher.database.SupportFactory;

/**
 * SQLCipher-encrypted Room database. The passphrase comes from
 * {@link DatabaseKey} and is never hardcoded. Version 1, no destructive
 * migration fallback — a POS must never silently wipe its own data.
 */
@Database(entities = {SettingEntity.class}, version = 1, exportSchema = true)
public abstract class PotentialDatabase extends RoomDatabase {

    public static final String DB_NAME = "potential.db";

    private static volatile PotentialDatabase instance;

    public abstract SettingDao settingDao();

    @NonNull
    public static PotentialDatabase getInstance(@NonNull Context context) throws DatabaseKeyException {
        PotentialDatabase result = instance;
        if (result != null) {
            return result;
        }
        synchronized (PotentialDatabase.class) {
            if (instance == null) {
                Context appContext = context.getApplicationContext();
                SQLiteDatabase.loadLibs(appContext);
                byte[] passphrase = DatabaseKey.getOrCreatePassphrase(appContext);
                SupportFactory factory = new SupportFactory(passphrase);
                instance = Room.databaseBuilder(appContext, PotentialDatabase.class, DB_NAME)
                        .openHelperFactory(factory)
                        .build();
            }
            return instance;
        }
    }
}
