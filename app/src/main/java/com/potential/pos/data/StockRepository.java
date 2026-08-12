package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.StockDao;
import com.potential.pos.data.dao.StockMovementHistoryRow;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockCountEntity;
import com.potential.pos.data.entity.StockCountLineEntity;
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.model.ReceivingLine;
import com.potential.pos.model.User;
import com.potential.pos.money.BusinessDate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

    /**
     * Posts a goods receipt from domain arguments — the basket lines, the reference, the acting
     * user — and returns the new receipt's id. {@link GoodsReceiptEntity} and
     * {@link StockBatchEntity} are built here, in one place, instead of by every caller; see
     * AUDIT.md item 3 for why a caller building them itself was a real risk.
     */
    public void postReceipt(@NonNull User actingUser, @Nullable String reference,
                             @NonNull List<ReceivingLine> lines,
                             @NonNull Callback<Long> callback, @Nullable FailureCallback onError) {
        executor.execute(() ->
                run(() -> postReceipt(dao(), actingUser, reference, lines), callback, onError));
    }

    /**
     * The construction logic {@link #postReceipt} above wraps in an executor — split out, static
     * and package-private, so a test can exercise exactly this against a plain in-memory
     * database, with no executor, no {@code Context}, and no SQLCipher/Keystore involved.
     */
    static long postReceipt(StockDao dao, User actingUser, @Nullable String reference,
                             List<ReceivingLine> lines) {
        long now = System.currentTimeMillis();
        int businessDate = BusinessDate.forEpochMillis(now);

        long totalCost = 0;
        List<StockBatchEntity> batchLines = new ArrayList<>(lines.size());
        for (ReceivingLine line : lines) {
            totalCost += line.lineCostWhole();
            batchLines.add(new StockBatchEntity(0, UUID.randomUUID().toString(), line.product.id,
                    line.expiryDate, line.qtyMilli, line.qtyMilli, line.unitCostWhole * 1000,
                    now, businessDate, null));
        }

        GoodsReceiptEntity receipt = new GoodsReceiptEntity(0, UUID.randomUUID().toString(),
                reference, actingUser.id, now, businessDate, totalCost, null);

        return dao.postReceipt(receipt, batchLines).id;
    }

    public void movementsForProduct(long productId, @NonNull Callback<List<StockMovementEntity>> callback,
                                     @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().movementsForProduct(productId), callback, onError));
    }

    /** Newest first, each with the cashier/owner who made it — see Part 4, "Stock history". */
    public void historyForProduct(long productId, @NonNull Callback<List<StockMovementHistoryRow>> callback,
                                   @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().historyForProduct(productId), callback, onError));
    }

    public void batchesForProduct(long productId, @NonNull Callback<List<StockBatchEntity>> callback,
                                   @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().batchesForProduct(productId), callback, onError));
    }

    /** Re-derives every product's stock cache from the movement ledger. See DESIGN.md §3.4. */
    public void recalculateStock(@Nullable Callback<Void> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            new RecalculateStockUseCase(dao()).recalculate();
            return null;
        }, callback, onError));
    }

    /**
     * A manual stock correction. {@code batchId} is non-null only when the
     * owner picked one explicitly (a tracks_expiry product) — see
     * {@link StockDao#postAdjustment}.
     */
    public void postAdjustment(long productId, @Nullable Long batchId, long qtyMilliSigned,
                                String reasonType, @Nullable String note, long userId,
                                @NonNull Callback<Void> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            long now = System.currentTimeMillis();
            dao().postAdjustment(productId, batchId, qtyMilliSigned, reasonType, note, userId,
                    now, BusinessDate.forEpochMillis(now));
            return null;
        }, callback, onError));
    }

    public void currentOpenCount(@NonNull Callback<StockCountEntity> callback,
                                  @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().currentOpenCount(), callback, onError));
    }

    public void startCount(long userId, @NonNull Callback<StockCountEntity> callback,
                            @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            long now = System.currentTimeMillis();
            return dao().startCount(userId, now, BusinessDate.forEpochMillis(now));
        }, callback, onError));
    }

    public void linesForCount(long countId, @NonNull Callback<List<StockCountLineEntity>> callback,
                               @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().linesForCount(countId), callback, onError));
    }

    public void recordCount(long lineId, long countedQtyMilli, @Nullable Callback<Void> callback,
                             @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().recordCount(lineId, countedQtyMilli, System.currentTimeMillis());
            return null;
        }, callback, onError));
    }

    public void abandonCount(long countId, @Nullable Callback<Void> callback,
                              @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().abandonCount(countId);
            return null;
        }, callback, onError));
    }

    public void postCount(long countId, long userId, @NonNull Callback<StockCountEntity> callback,
                           @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            long now = System.currentTimeMillis();
            return dao().postCount(countId, userId, now, BusinessDate.forEpochMillis(now));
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
