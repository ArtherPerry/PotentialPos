package com.potential.pos.data.dao;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.ProductEntity;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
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
    private SaleDao saleDao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        reportDao = database.reportDao();
        productDao = database.productDao();
        stockDao = database.stockDao();
        saleDao = database.saleDao();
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

    /**
     * The refund-netting trap: a fully-refunded sale must contribute
     * exactly zero net units/revenue, leaving only the untouched first
     * sale. Two wrong implementations exist and this scenario tells them
     * apart from the correct one and from each other:
     * <ul>
     * <li>Ignoring refunds entirely (summing only rows still {@code
     * status = 'COMPLETED'} or excluding {@code REFUND_OF} without ever
     * subtracting it) reads the refunded sale's original 10 units as still
     * outstanding — 30 units / 15,000 revenue, both too high.
     * <li>Filtering strictly to {@code status = 'COMPLETED'} (which drops
     * the second sale the moment it flips to {@code REFUNDED}) and then
     * separately subtracting the refund's quantity double-subtracts it —
     * 10 units / 5,000 revenue, both too low.
     * </ul>
     * The correct net — summing every row regardless of status, since a
     * {@code REFUND_OF} row's own negative amounts already net against the
     * original's untouched positive ones — is 20 units / 10,000 revenue.
     */
    @Test
    public void salesRanking_netsAFullyRefundedSale_toZero_notDoubleCountedNorIgnored() {
        long productId = insertProductWithValuation("Rice", 0L, 300_000L, 500L);

        recordSale(productId, "Rice", 20, 500L); // untouched — never refunded
        SaleEntity secondSale = recordSale(productId, "Rice", 10, 500L);
        saleDao.refund(secondSale.id, 1L, "Customer return", System.currentTimeMillis(), TODAY);

        List<ProductSalesRankingRow> rows = reportDao.salesRankingByRevenue(TODAY, TODAY);

        assertEquals(1, rows.size());
        ProductSalesRankingRow row = rows.get(0);
        assertEquals(Qty.fromWhole(20), row.unitsSoldMilli);
        assertEquals(10_000L, row.revenue);
        assertEquals(6_000L, row.cogs); // 20 units * 300 avg cost
        assertEquals(4_000L, row.marginAmount);
        assertEquals(40.0, row.marginPercent, 0.001);
    }

    @Test
    public void salesRanking_byRevenueAndByUnits_disagreeOnOrder() {
        long cheapFastMover = insertProductWithValuation("Cheap, sells a lot", 0L, 20L, 50L);
        recordSale(cheapFastMover, "Cheap, sells a lot", 100, 50L); // 100 units, 5,000 revenue
        long expensiveSlowMover = insertProductWithValuation("Expensive, sells rarely", 0L, 1_000_000L, 2_000L);
        recordSale(expensiveSlowMover, "Expensive, sells rarely", 5, 2_000L); // 5 units, 10,000 revenue

        List<ProductSalesRankingRow> byRevenue = reportDao.salesRankingByRevenue(TODAY, TODAY);
        assertEquals("Higher revenue ranks first even with far fewer units",
                expensiveSlowMover, byRevenue.get(0).productId);
        assertEquals(cheapFastMover, byRevenue.get(1).productId);

        List<ProductSalesRankingRow> byUnits = reportDao.salesRankingByUnits(TODAY, TODAY);
        assertEquals("More units ranks first even with far lower revenue",
                cheapFastMover, byUnits.get(0).productId);
        assertEquals(expensiveSlowMover, byUnits.get(1).productId);
    }

    @Test
    public void dailySummaryReport_groupsByDate_andKeepsRefundAndRoundingSeparateFromTheDayTheyLand() {
        int refundDay = TODAY + 1;

        // Day 1: a cash sale with rounding, and an unrounded digital sale.
        recordSaleAt(TODAY, 1000L, 50L, 1050L, SaleTenderEntity.METHOD_CASH);
        SaleEntity digitalSale = recordSaleAt(TODAY, 2000L, 0L, 2000L, SaleTenderEntity.METHOD_KPAY);
        // Day 2: the digital sale is refunded — a different business date
        // than the original sale, so it must land on day 2's row, not day 1's.
        saleDao.refund(digitalSale.id, 1L, "Customer return", System.currentTimeMillis(), refundDay);

        List<DailySummaryRow> rows = reportDao.dailySummaryReport(TODAY, refundDay);

        assertEquals(2, rows.size());
        DailySummaryRow day2 = rows.get(0); // DESC order — refund day first
        DailySummaryRow day1 = rows.get(1);

        assertEquals(refundDay, day2.businessDate);
        assertEquals(0, day2.saleCount);
        assertEquals(0L, day2.cashTotal);
        assertEquals(0L, day2.digitalTotal);
        assertEquals(2000L, day2.refundTotal);
        assertEquals(0L, day2.roundingTotal);
        assertEquals(-2000L, day2.netTotal);

        assertEquals(TODAY, day1.businessDate);
        assertEquals(2, day1.saleCount);
        assertEquals(1050L, day1.cashTotal);
        assertEquals(2000L, day1.digitalTotal);
        assertEquals(0L, day1.refundTotal);
        assertEquals("Only the cash sale rounded; the digital sale must not contribute",
                50L, day1.roundingTotal);
        assertEquals(3050L, day1.netTotal);
    }

    private SaleEntity recordSaleAt(int businessDate, long subtotal, long roundingAdjustment,
                                     long total, String tenderMethod) {
        SaleEntity sale = new SaleEntity(0, "uid-" + System.nanoTime(), "", 0,
                SaleEntity.STATUS_COMPLETED, null, 1L, System.currentTimeMillis(), businessDate,
                subtotal, roundingAdjustment, total, null);
        SaleLineEntity line = new SaleLineEntity(0, 0, 0, 1L, "Item", Qty.ONE, total, total);
        SaleTenderEntity tender = new SaleTenderEntity(0, 0, tenderMethod, total, total, 0L, null);
        return saleDao.recordSale(sale, List.of(line), List.of(tender));
    }

    private SaleEntity recordSale(long productId, String productName, long qtyWhole, long unitPrice) {
        long lineTotal = qtyWhole * unitPrice;
        SaleEntity sale = new SaleEntity(0, "uid-" + System.nanoTime(), "", 0,
                SaleEntity.STATUS_COMPLETED, null, 1L, System.currentTimeMillis(), TODAY,
                lineTotal, 0L, lineTotal, null);
        SaleLineEntity line = new SaleLineEntity(0, 0, 0, productId, productName,
                Qty.fromWhole(qtyWhole), unitPrice, lineTotal);
        SaleTenderEntity tender = new SaleTenderEntity(0, 0, SaleTenderEntity.METHOD_CASH,
                lineTotal, lineTotal, 0L, null);
        return saleDao.recordSale(sale, List.of(line), List.of(tender));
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
