package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.DailySummary;
import com.potential.pos.data.dao.SaleDao;
import com.potential.pos.data.dao.SaleHistoryRow;
import com.potential.pos.data.dao.UserDao;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.data.entity.UserEntity;
import com.potential.pos.model.CartLine;
import com.potential.pos.model.TenderDetails;
import com.potential.pos.model.User;
import com.potential.pos.money.BusinessDate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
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

    /**
     * Records a completed sale from domain arguments — the cart lines, the tender, the acting
     * user — and returns the new sale's id. {@link SaleEntity}, {@link SaleLineEntity} and
     * {@link SaleTenderEntity} are built here, in one place, instead of by every caller; see
     * AUDIT.md item 3 for why a caller building them itself was a real risk.
     */
    public void recordSale(@NonNull User actingUser, @NonNull List<CartLine> lines, long subtotal,
                            long roundingAdjustment, long total, @NonNull TenderDetails tender,
                            @NonNull Callback<Long> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> recordSale(dao(), actingUser, lines, subtotal,
                roundingAdjustment, total, tender), callback, onError));
    }

    /**
     * The construction logic {@link #recordSale} above wraps in an executor — split out, static
     * and package-private, so a test can exercise exactly this against a plain in-memory
     * database, with no executor, no {@code Context}, and no SQLCipher/Keystore involved.
     */
    static long recordSale(SaleDao dao, User actingUser, List<CartLine> lines, long subtotal,
                            long roundingAdjustment, long total, TenderDetails tender) {
        long now = System.currentTimeMillis();
        int businessDate = BusinessDate.forEpochMillis(now);

        SaleEntity sale = new SaleEntity(0, UUID.randomUUID().toString(), "", 0,
                SaleEntity.STATUS_COMPLETED, null, actingUser.id, now, businessDate,
                subtotal, roundingAdjustment, total, null);

        List<SaleLineEntity> saleLines = new ArrayList<>(lines.size());
        for (CartLine line : lines) {
            saleLines.add(new SaleLineEntity(0, 0, 0, line.product.id, line.product.name,
                    line.qtyMilli, line.product.price, line.lineTotal()));
        }

        List<SaleTenderEntity> tenders = Collections.singletonList(new SaleTenderEntity(
                0, 0, tender.method, total, tender.tenderedAmount, tender.changeAmount,
                tender.reference));

        return dao.recordSale(sale, saleLines, tenders).id;
    }

    public void byId(long id, @NonNull Callback<SaleEntity> callback,
                      @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().byId(id), callback, onError));
    }

    public void byReceiptNo(String receiptNo, @NonNull Callback<SaleEntity> callback,
                             @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().byReceiptNo(receiptNo), callback, onError));
    }

    /**
     * Sales for one business date. {@code actingUser}'s role decides the
     * scope — a STAFF user only ever sees their own sales, an OWNER sees
     * everyone's — and that decision is made here, not left to the caller,
     * so a screen cannot accidentally pass the wrong filter.
     */
    public void historyForDate(@NonNull User actingUser, int businessDate,
                                @NonNull Callback<List<SaleHistoryRow>> callback,
                                @Nullable FailureCallback onError) {
        Long restrictToUserId = actingUser.isOwner() ? null : actingUser.id;
        executor.execute(() ->
                run(() -> dao().historyForDate(businessDate, restrictToUserId), callback, onError));
    }

    /** Same permission scoping as {@link #historyForDate}. */
    public void summaryForDate(@NonNull User actingUser, int businessDate,
                                @NonNull Callback<DailySummary> callback,
                                @Nullable FailureCallback onError) {
        Long restrictToUserId = actingUser.isOwner() ? null : actingUser.id;
        executor.execute(() ->
                run(() -> dao().summaryForDate(businessDate, restrictToUserId), callback, onError));
    }

    public void saleDetail(long saleId, @NonNull Callback<SaleDetail> callback,
                            @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            SaleDao dao = dao();
            SaleEntity sale = dao.byId(saleId);
            if (sale == null) {
                throw new IllegalArgumentException("Sale not found: " + saleId);
            }
            List<SaleLineEntity> lines = dao.linesForSale(saleId);
            List<SaleTenderEntity> tenders = dao.tendersForSale(saleId);
            UserEntity cashier = userDao().findById(sale.userId);
            String cashierName = cashier == null ? "" : cashier.displayName;
            return new SaleDetail(sale, lines, tenders, cashierName);
        }, callback, onError));
    }

    /**
     * Refunds {@code originalSaleId} immediately — there is no approval
     * queue in this shop. {@code note} is required; see
     * {@link SaleDao#refund} for the atomicity and re-refund guarantees.
     */
    public void refund(long originalSaleId, @NonNull User actingUser, String note,
                        @NonNull Callback<SaleEntity> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            long now = System.currentTimeMillis();
            int businessDate = BusinessDate.forEpochMillis(now);
            return dao().refund(originalSaleId, actingUser.id, note, now, businessDate);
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

    private SaleDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).saleDao();
    }

    private UserDao userDao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).userDao();
    }
}
