package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.SettingDao;
import com.potential.pos.data.entity.SettingEntity;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * All Room access happens on a single background thread; results (or
 * failures) are delivered back on the main thread through the callback
 * interfaces below. Room throws if queried on the main thread and this is
 * the first data-access class in the app, so this establishes the
 * threading pattern the rest of the data layer should follow.
 */
public final class SettingRepository {

    public interface Callback<T> {
        void onResult(T result);
    }

    public interface FailureCallback {
        void onError(Exception e);
    }

    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Context appContext;

    public SettingRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void get(String key, @NonNull Callback<SettingEntity> callback,
                     @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().get(key), callback, onError));
    }

    public void upsert(String key, String value, @Nullable Callback<Void> callback,
                        @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().upsert(key, value);
            return null;
        }, callback, onError));
    }

    public void getAll(@NonNull Callback<List<SettingEntity>> callback,
                        @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().getAll(), callback, onError));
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

    private SettingDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).settingDao();
    }
}
