package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.DailySummaryRow;
import com.potential.pos.data.dao.ExpiryReportTotals;
import com.potential.pos.data.dao.LowStockRow;
import com.potential.pos.data.dao.ProductSalesRankingRow;
import com.potential.pos.data.dao.ReportDao;
import com.potential.pos.data.dao.StockValuationTotals;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * See SettingRepository for the threading pattern this follows. Reports are
 * OWNER ONLY — each report screen enforces that, not this class.
 */
public final class ReportRepository {

    public interface Callback<T> {
        void onResult(T result);
    }

    public interface FailureCallback {
        void onError(Exception e);
    }

    /** Revenue and units rank differently — a cheap fast-mover can lead one and trail the other. */
    public enum SalesRankingSort {
        REVENUE, UNITS
    }

    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Context appContext;

    public ReportRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    /** {@code windowDays} from today — e.g. 60 shows everything expiring in the next 60 days, plus anything already expired. */
    public void expiryReport(int windowDays, @NonNull Callback<ExpiryReportResult> callback,
                              @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            int today = businessDateFor(System.currentTimeMillis());
            int windowEnd = addDays(today, windowDays);
            ReportDao dao = dao();
            ExpiryReportTotals totals = dao.expiryReportTotals(windowEnd);
            return new ExpiryReportResult(dao.expiryReport(windowEnd, today), totals, today);
        }, callback, onError));
    }

    public void lowStockReport(@NonNull Callback<List<LowStockRow>> callback,
                                @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().lowStockReport(), callback, onError));
    }

    public void stockValuationReport(@NonNull Callback<StockValuationResult> callback,
                                      @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            ReportDao dao = dao();
            StockValuationTotals totals = dao.stockValuationTotals();
            return new StockValuationResult(dao.stockValuationReport(), totals);
        }, callback, onError));
    }

    /** The trailing {@code windowDays} days including today — e.g. 30 means today and the 29 days before it. */
    public void productSalesRanking(int windowDays, SalesRankingSort sort,
                                     @NonNull Callback<List<ProductSalesRankingRow>> callback,
                                     @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            int today = businessDateFor(System.currentTimeMillis());
            int startDate = addDays(today, -(windowDays - 1));
            return sort == SalesRankingSort.UNITS
                    ? dao().salesRankingByUnits(startDate, today)
                    : dao().salesRankingByRevenue(startDate, today);
        }, callback, onError));
    }

    /** The trailing {@code windowDays} days including today, one row per date with any activity. */
    public void dailySummaryReport(int windowDays, @NonNull Callback<List<DailySummaryRow>> callback,
                                    @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            int today = businessDateFor(System.currentTimeMillis());
            int startDate = addDays(today, -(windowDays - 1));
            return dao().dailySummaryReport(startDate, today);
        }, callback, onError));
    }

    private static int businessDateFor(long epochMillis) {
        LocalDate date = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
                .toLocalDate();
        return date.getYear() * 10000 + date.getMonthValue() * 100 + date.getDayOfMonth();
    }

    private static int addDays(int yyyymmdd, int days) {
        LocalDate date = LocalDate.of(yyyymmdd / 10000, (yyyymmdd / 100) % 100, yyyymmdd % 100);
        LocalDate shifted = date.plusDays(days);
        return shifted.getYear() * 10000 + shifted.getMonthValue() * 100 + shifted.getDayOfMonth();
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

    private ReportDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).reportDao();
    }
}
