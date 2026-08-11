package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.ReceivingDraftDao;
import com.potential.pos.data.entity.ReceivingDraftLineEntity;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The unposted goods-receiving basket. Deliberately its own repository, not
 * folded into {@link StockRepository} — a draft must never be reachable
 * from anything that also touches {@code stock_batch}/{@code
 * stock_movement}, so keeping the classes separate keeps that true by
 * construction, not just by convention.
 */
public final class ReceivingDraftRepository {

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

    public ReceivingDraftRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void getAll(@NonNull Callback<List<ReceivingDraftLineEntity>> callback,
                        @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().getAll(), callback, onError));
    }

    public void add(long productId, long qtyMilli, long unitCostMilli, @Nullable Integer expiryDate,
                     @Nullable Callback<Long> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            ReceivingDraftLineEntity line = new ReceivingDraftLineEntity(0, productId, qtyMilli,
                    unitCostMilli, expiryDate, System.currentTimeMillis());
            return dao().insert(line);
        }, callback, onError));
    }

    public void remove(long draftLineId, @Nullable Callback<Void> callback,
                        @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().delete(draftLineId);
            return null;
        }, callback, onError));
    }

    public void clear(@Nullable Callback<Void> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().clear();
            return null;
        }, callback, onError));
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

    private ReceivingDraftDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).receivingDraftDao();
    }
}
