package com.potential.pos.data.dao;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.ProductEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.money.Qty;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/**
 * Runs against a plain in-memory Room database (no SQLCipher) — see
 * SaleDaoTest for why. Covers the expiry report's ranking rules.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ReportDaoTest {

    private static final int TODAY = 20260101;
    private static final int WINDOW_END = 20260301;

    private PotentialDatabase database;
    private ReportDao reportDao;
    private ProductDao productDao;
    private StockDao stockDao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        reportDao = database.reportDao();
        productDao = database.productDao();
        stockDao = database.stockDao();
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void expiryReport_ranksByCostValue_notByDate() {
        long productSoonButCheap = insertProduct("Cheap, expires soon");
        receive(productSoonButCheap, 10, 100_000L, 20260110); // 9 days out, cost value 1,000
        long productLaterButExpensive = insertProduct("Expensive, expires later");
        receive(productLaterButExpensive, 5, 1_000_000L, 20260201); // 31 days out, cost value 5,000

        List<ExpiryReportRow> rows = reportDao.expiryReport(WINDOW_END, TODAY);

        assertEquals(2, rows.size());
        assertEquals("Higher cost value must rank first despite expiring later",
                productLaterButExpensive, rows.get(0).productId);
        assertEquals(5000L, rows.get(0).costValue);
        assertEquals(productSoonButCheap, rows.get(1).productId);
        assertEquals(1000L, rows.get(1).costValue);
    }

    @Test
    public void expiryReport_sortsAlreadyExpiredAboveUnexpired_regardlessOfValue() {
        long expiredLowValue = insertProduct("Expired, low value");
        receive(expiredLowValue, 1, 10_000L, 20251225); // already past TODAY, cost value 10
        long unexpiredHighValue = insertProduct("Not expired, high value");
        receive(unexpiredHighValue, 100, 1_000_000L, 20260115); // still ahead, cost value 100,000

        List<ExpiryReportRow> rows = reportDao.expiryReport(WINDOW_END, TODAY);

        assertEquals(2, rows.size());
        assertEquals("An already-expired batch must sort first even though its value is far lower",
                expiredLowValue, rows.get(0).productId);
        assertEquals(10L, rows.get(0).costValue);
        assertEquals(unexpiredHighValue, rows.get(1).productId);
        assertEquals(100_000L, rows.get(1).costValue);
    }

    @Test
    public void expiryReportTotals_matchesTheSumOfTheRows() {
        long productA = insertProduct("A");
        receive(productA, 10, 100_000L, 20260110);
        long productB = insertProduct("B");
        receive(productB, 5, 1_000_000L, 20260201);

        List<ExpiryReportRow> rows = reportDao.expiryReport(WINDOW_END, TODAY);
        ExpiryReportTotals totals = reportDao.expiryReportTotals(WINDOW_END);

        long expectedQty = 0;
        long expectedCost = 0;
        long expectedRetail = 0;
        for (ExpiryReportRow row : rows) {
            expectedQty += row.qtyRemainingMilli;
            expectedCost += row.costValue;
            expectedRetail += row.retailValue;
        }

        assertEquals(expectedQty, totals.totalQtyMilli);
        assertEquals(expectedCost, totals.totalCostValue);
        assertEquals(expectedRetail, totals.totalRetailValue);
    }

    @Test
    public void expiryReport_excludesBatchesOutsideTheWindowAndFullyConsumedBatches() {
        long farFuture = insertProduct("Far future");
        receive(farFuture, 10, 100_000L, 20270101); // outside the window entirely

        long consumed = insertProduct("Fully consumed");
        receive(consumed, 10, 100_000L, 20260110);
        // Manually zero out its remaining quantity — nothing left at risk.
        List<StockBatchEntity> batches = stockDao.batchesForProduct(consumed);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE stock_batch SET qty_remaining_milli = 0 WHERE id = " + batches.get(0).id);

        List<ExpiryReportRow> rows = reportDao.expiryReport(WINDOW_END, TODAY);
        assertEquals(0, rows.size());
    }

    @Test
    public void lowStockReport_includesNegativeStock_evenWithNoReorderLevelSet() {
        long negativeNoThreshold = insertProduct("Negative, no reorder level", 0L, -3000L, false);
        long belowReorder = insertProduct("Below reorder level", 10_000L, 8_000L, false);

        List<LowStockRow> rows = reportDao.lowStockReport();

        assertEquals(2, rows.size());
        assertEquals("Negative stock must sort first regardless of shortfall size",
                negativeNoThreshold, rows.get(0).productId);
        assertEquals(belowReorder, rows.get(1).productId);
        assertEquals(2_000L, rows.get(1).shortfallMilli);
    }

    @Test
    public void lowStockReport_excludesProductsAboveReorderLevelAndArchivedProducts() {
        insertProduct("Above reorder level", 10_000L, 20_000L, false);
        insertProduct("Archived but negative", 0L, -5_000L, true);
        long belowReorder = insertProduct("Below reorder level", 5_000L, 1_000L, false);

        List<LowStockRow> rows = reportDao.lowStockReport();

        assertEquals(1, rows.size());
        assertEquals(belowReorder, rows.get(0).productId);
    }

    @Test
    public void stockValuationReport_sortsByCostValueDescending_andExcludesNegativeStock() {
        long higherValue = insertProductWithValuation("Higher cost value", 50_000L, 200_000L, 150L);
        long lowerValue = insertProductWithValuation("Lower cost value", 10_000L, 500_000L, 800L);
        insertProductWithValuation("Negative stock", -5_000L, 100_000L, 150L);

        List<StockValuationRow> rows = reportDao.stockValuationReport();

        assertEquals(2, rows.size());
        assertEquals("Higher cost value must rank first",
                higherValue, rows.get(0).productId);
        assertEquals(10_000L, rows.get(0).costValue);
        assertEquals(lowerValue, rows.get(1).productId);
        assertEquals(5_000L, rows.get(1).costValue);
    }

    @Test
    public void stockValuationTotals_matchesSumOfRows_andComputesMargin() {
        insertProductWithValuation("A", 50_000L, 200_000L, 150L); // cost 10,000 · retail 7,500
        insertProductWithValuation("B", 10_000L, 500_000L, 800L); // cost 5,000 · retail 8,000

        StockValuationTotals totals = reportDao.stockValuationTotals();

        assertEquals(15_000L, totals.totalCostValue);
        assertEquals(15_500L, totals.totalRetailValue);
        assertEquals(500L, totals.totalMargin);
    }

    private long insertProductWithValuation(String name, long stockQtyMilli, long avgCostMilli,
                                             long price) {
        ProductEntity entity = new ProductEntity(0, "uid-" + System.nanoTime(), name,
                name.toLowerCase(java.util.Locale.ROOT), 0, null, "pcs", price, true, 0L,
                stockQtyMilli, avgCostMilli, false, System.currentTimeMillis(),
                System.currentTimeMillis());
        return productDao.insert(entity);
    }

    private long insertProduct(String name) {
        return insertProduct(name, 0L, 0L, false);
    }

    private long insertProduct(String name, long reorderLevelMilli, long stockQtyMilli,
                                boolean archived) {
        ProductEntity entity = new ProductEntity(0, "uid-" + System.nanoTime(), name,
                name.toLowerCase(java.util.Locale.ROOT), 0, null, "pcs", 1000L, true,
                reorderLevelMilli, stockQtyMilli, 0L, archived, System.currentTimeMillis(),
                System.currentTimeMillis());
        return productDao.insert(entity);
    }

    private void receive(long productId, long qtyWhole, long unitCostMilli, int expiryDate) {
        GoodsReceiptEntity receipt = new GoodsReceiptEntity(0, "uid-" + System.nanoTime(),
                "Supplier", 1L, System.currentTimeMillis(), TODAY, 0L, null);
        StockBatchEntity line = new StockBatchEntity(0, "uid-" + System.nanoTime(), productId,
                expiryDate, Qty.fromWhole(qtyWhole), Qty.fromWhole(qtyWhole), unitCostMilli,
                System.currentTimeMillis(), TODAY, null);
        stockDao.postReceipt(receipt, List.of(line));
    }
}
