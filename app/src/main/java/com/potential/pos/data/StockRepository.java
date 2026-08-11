package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.StockDao;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockMovementEntity;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * See SettingRepository for the threading pattern this follows. The
 * atomicity guarantee for {@link #postReceipt} comes from
 * {@link StockDao#postReceipt}, the single {@code @Transaction} boundary —
 * this class only moves the call off the main thread.
 */
public final class StockRepository {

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

    public StockRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void postReceipt(GoodsReceiptEntity receipt, List<StockBatchEntity> lines,
                             @NonNull Callback<GoodsReceiptEntity> callback,
                             @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().postReceipt(receipt, lines), callback, onError));
    }

    public void movementsForProduct(long productId, @NonNull Callback<List<StockMovementEntity>> callback,
                                     @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().movementsForProduct(productId), callback, onError));
    }

    /** Re-derives every product's stock cache from the movement ledger. See DESIGN.md §3.4. */
    public void recalculateStock(@Nullable Callback<Void> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            new RecalculateStockUseCase(dao()).recalculate();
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

    private StockDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).stockDao();
    }
}
