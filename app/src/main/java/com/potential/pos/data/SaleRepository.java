package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.SaleDao;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * See SettingRepository for the threading pattern this follows. The
 * atomicity guarantee for {@link #recordSale} comes from
 * {@link SaleDao#recordSale}, which is the single {@code @Transaction}
 * boundary — this class only moves the call off the main thread.
 */
public final class SaleRepository {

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

    public SaleRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void recordSale(SaleEntity sale, List<SaleLineEntity> lines,
                            List<SaleTenderEntity> tenders, @NonNull Callback<SaleEntity> callback,
                            @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().recordSale(sale, lines, tenders), callback, onError));
    }

    public void byId(long id, @NonNull Callback<SaleEntity> callback,
                      @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().byId(id), callback, onError));
    }

    public void byReceiptNo(String receiptNo, @NonNull Callback<SaleEntity> callback,
                             @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().byReceiptNo(receiptNo), callback, onError));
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

    private SaleDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).saleDao();
    }
}
