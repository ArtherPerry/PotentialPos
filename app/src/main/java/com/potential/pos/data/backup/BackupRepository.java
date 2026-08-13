package com.potential.pos.data.backup;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.potential.pos.BuildConfig;
import com.potential.pos.data.DatabaseKey;
import com.potential.pos.data.DatabaseKeyException;
import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.ShopQr;
import com.potential.pos.data.dao.BackupDao;

import net.sqlcipher.database.SQLiteDatabase;
import net.sqlcipher.database.SupportFactory;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * All Room access happens on a single background thread; results (or failures) are delivered
 * back on the main thread. See {@code SettingRepository} for the pattern this follows.
 *
 * <p>Export and preview are thin executor wrappers around package-private static twins that take
 * a {@link BackupDao} directly, so their business logic (payload shape, encryption, header
 * checks) can be tested against a plain in-memory Room database — see {@code UserRepository} for
 * the same split. The final restore commit cannot follow that split as cleanly: swapping the live
 * SQLCipher-encrypted file for a freshly restored one is inherently a real-file, real-Context
 * operation, in the same way {@code DatabaseKey}'s AndroidKeyStore wrapping is never exercised by
 * a Robolectric test either. Its individual pieces (schema check, JSON decode, DAO insert) are
 * each covered where they can be — see {@code BackupFormatTest} and {@code
 * BackupRepositoryTest} — but the file swap itself is production-only code.
 */
public final class BackupRepository {

    public interface Callback<T> {
        void onResult(T result);
    }

    public interface FailureCallback {
        void onError(Exception e);
    }

    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static final String TEMP_SUFFIX = ".restore_tmp";
    private static final String OLD_SUFFIX = ".restore_old";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Context appContext;

    public BackupRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    /** Writes a full backup — every table plus the shop QR, if one is set — to {@code out}. */
    public void export(@NonNull OutputStream out, boolean encrypted, @Nullable char[] passphrase,
                        @Nullable Callback<Void> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            BackupHeader header = new BackupHeader(BackupFormat.FORMAT_VERSION, encrypted,
                    BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE,
                    PotentialDatabase.SCHEMA_VERSION, System.currentTimeMillis());
            export(dao(), ShopQr.label(appContext),
                    ShopQr.isConfigured(appContext) ? readFile(ShopQr.imageFile(appContext)) : null,
                    header, passphrase, out);
            return null;
        }, callback, onError));
    }

    static void export(BackupDao dao, @Nullable String qrLabel, @Nullable byte[] qrImage,
                        BackupHeader header, @Nullable char[] passphrase, OutputStream out)
            throws IOException, GeneralSecurityException, JSONException {
        BackupTables tables = dao.readAll();
        tables.shopQrLabel = qrLabel;
        tables.shopQrImage = qrImage;
        byte[] payload = BackupJsonCodec.encode(tables);
        BackupFormat.write(out, header, payload, passphrase);
    }

    /** Reads just the header — safe to call before asking the owner for a passphrase. */
    public void readHeader(@NonNull InputStream in, @NonNull Callback<BackupHeader> callback,
                            @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> BackupFormat.readHeader(in), callback, onError));
    }

    /**
     * Decrypts (if needed) and decodes the payload just far enough to report row counts, without
     * writing anything. A wrong passphrase surfaces here as {@link BackupWrongPassphraseException}.
     */
    public void previewCounts(@NonNull InputStream in, @NonNull BackupHeader header,
                               @Nullable char[] passphrase, @NonNull Callback<RestoreCounts> callback,
                               @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> previewCounts(in, header, passphrase), callback, onError));
    }

    /**
     * Same as the other {@link #previewCounts}, but for a stream positioned at the very start of
     * the file rather than one that already had its header consumed — convenient for callers
     * that reopen a fresh stream (e.g. from a SAF {@code Uri}) for each step of restore.
     */
    public void previewCounts(@NonNull InputStream in, @Nullable char[] passphrase,
                               @NonNull Callback<RestoreCounts> callback,
                               @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            BackupHeader header = BackupFormat.readHeader(in);
            return previewCounts(in, header, passphrase);
        }, callback, onError));
    }

    static RestoreCounts previewCounts(InputStream in, BackupHeader header,
                                        @Nullable char[] passphrase)
            throws IOException, GeneralSecurityException, JSONException {
        byte[] payload = BackupFormat.readPayload(in, header, passphrase);
        BackupTables tables = BackupJsonCodec.decode(payload);
        return new RestoreCounts(tables.sales.size(), tables.products.size(),
                tables.stockMovements.size());
    }

    static void checkSchemaVersion(BackupHeader header)
            throws BackupNewerSchemaException, BackupUnsupportedSchemaException {
        if (header.schemaVersion > PotentialDatabase.SCHEMA_VERSION) {
            throw new BackupNewerSchemaException(header.schemaVersion, PotentialDatabase.SCHEMA_VERSION);
        }
        if (header.schemaVersion < PotentialDatabase.SCHEMA_VERSION) {
            throw new BackupUnsupportedSchemaException(header.schemaVersion, PotentialDatabase.SCHEMA_VERSION);
        }
    }

    /**
     * Replaces the live database with the one in {@code in}. Builds and fully populates a
     * temporary database first; the live file is only touched after that succeeds, in one
     * rename. If anything fails before the swap, the existing database is untouched. Forces the
     * caller to re-login afterward is the caller's responsibility, not this method's — the
     * restored database has different users, and the current session's user id may not exist in
     * it.
     */
    public void restore(@NonNull InputStream in, @Nullable char[] passphrase,
                         @Nullable Callback<Void> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            restoreCommit(appContext, in, passphrase);
            return null;
        }, callback, onError));
    }

    private static void restoreCommit(Context appContext, InputStream in, @Nullable char[] passphrase)
            throws IOException, GeneralSecurityException, JSONException, DatabaseKeyException,
            BackupNewerSchemaException, BackupUnsupportedSchemaException {
        BackupHeader header = BackupFormat.readHeader(in);
        checkSchemaVersion(header);
        byte[] payload = BackupFormat.readPayload(in, header, passphrase);
        BackupTables tables = BackupJsonCodec.decode(payload);

        File tempFile = appContext.getDatabasePath(PotentialDatabase.DB_NAME + TEMP_SUFFIX);
        deleteDatabaseFiles(tempFile);

        SQLiteDatabase.loadLibs(appContext);
        byte[] dbPassphrase = DatabaseKey.getOrCreatePassphrase(appContext);
        SupportFactory factory = new SupportFactory(dbPassphrase);
        PotentialDatabase tempDb = Room.databaseBuilder(appContext, PotentialDatabase.class,
                        tempFile.getName())
                .openHelperFactory(factory)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .build();
        try {
            tempDb.backupDao().insertAll(tables);
        } finally {
            tempDb.close();
        }

        PotentialDatabase.closeAndReset();

        File liveFile = appContext.getDatabasePath(PotentialDatabase.DB_NAME);
        File oldFile = appContext.getDatabasePath(PotentialDatabase.DB_NAME + OLD_SUFFIX);
        deleteDatabaseFiles(oldFile);
        if (liveFile.exists() && !liveFile.renameTo(oldFile)) {
            throw new IOException("Could not move aside the existing database");
        }
        if (!tempFile.renameTo(liveFile)) {
            if (oldFile.exists()) {
                oldFile.renameTo(liveFile);
            }
            throw new IOException("Could not install the restored database");
        }
        deleteDatabaseFiles(oldFile);

        // Best-effort, and deliberately swallowed: the sale ledger is already safely swapped by
        // this point, so a caller seeing this method return successfully must be able to trust
        // that. A QR write failure here leaves the previous QR in place - recoverable by trying
        // the restore again, not a reason to report the whole restore as failed when it wasn't.
        try {
            if (tables.shopQrImage != null) {
                try (OutputStream imageOut = new FileOutputStream(ShopQr.imageFile(appContext))) {
                    imageOut.write(tables.shopQrImage);
                }
                ShopQr.setLabel(appContext, tables.shopQrLabel != null ? tables.shopQrLabel : "Shop QR");
            } else {
                ShopQr.clear(appContext);
            }
        } catch (IOException ignored) {
        }
    }

    private static void deleteDatabaseFiles(File dbFile) {
        new File(dbFile.getPath() + "-wal").delete();
        new File(dbFile.getPath() + "-shm").delete();
        new File(dbFile.getPath() + "-journal").delete();
        dbFile.delete();
    }

    @Nullable
    private static byte[] readFile(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private <T> void run(ThrowingSupplier<T> action, @Nullable Callback<T> callback,
                          @Nullable FailureCallback onError) {
        try {
            T result = action.get();
            if (callback != null) {
                mainHandler.post(() -> callback.onResult(result));
            }
        } catch (Exception e) {
            if (onError != null) {
                mainHandler.post(() -> onError.onError(e));
            }
        }
    }

    private BackupDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).backupDao();
    }
}
