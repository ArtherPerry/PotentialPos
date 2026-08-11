package com.potential.pos.data.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.RecalculateStockUseCase;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.ProductEntity;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockCountEntity;
import com.potential.pos.data.entity.StockCountLineEntity;
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.money.Qty;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Runs against a plain in-memory Room database (no SQLCipher) — see
 * SaleDaoTest for why. Covers goods receiving: posting, moving-average
 * cost, the running balance, atomicity, and recalculation from the ledger.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StockDaoTest {

    private static final int BUSINESS_DATE = 20260808;

    private PotentialDatabase database;
    private StockDao stockDao;
    private ProductDao productDao;
    private SaleDao saleDao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        stockDao = database.stockDao();
        productDao = database.productDao();
        saleDao = database.saleDao();
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void postReceipt_createsBatchMovementAndUpdatesCache() {
        long productId = insertProduct("Rice", false);
        StockBatchEntity line = newLine(productId, Qty.fromWhole(24), 300_000L, null);

        GoodsReceiptEntity posted = stockDao.postReceipt(newReceipt(), List.of(line));
        assertTrue(posted.id > 0);

        List<StockBatchEntity> batches = stockDao.batchesForProduct(productId);
        assertEquals(1, batches.size());
        StockBatchEntity batch = batches.get(0);
        assertEquals(Qty.fromWhole(24), batch.qtyReceivedMilli);
        assertEquals(Qty.fromWhole(24), batch.qtyRemainingMilli);
        assertEquals(300_000L, batch.unitCostMilli);
        assertEquals(Long.valueOf(posted.id), batch.receiptId);

        List<StockMovementEntity> movements = stockDao.movementsForProduct(productId);
        assertEquals(1, movements.size());
        StockMovementEntity movement = movements.get(0);
        assertEquals(StockMovementEntity.TYPE_RECEIVE, movement.type);
        assertEquals(Qty.fromWhole(24), movement.qtyMilli);
        assertEquals(Qty.fromWhole(24), movement.balanceAfterMilli);
        assertEquals(Long.valueOf(batch.id), movement.batchId);

        ProductEntity product = productDao.byId(productId);
        assertEquals(Qty.fromWhole(24), product.stockQtyMilli);
        assertEquals(300_000L, product.avgCostMilli);
    }

    @Test
    public void movingAverageCost_isCorrectAcrossASequenceOfReceiptsAtDifferentCosts() {
        long productId = insertProduct("Rice", false);

        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(24), 300_000L, null)));
        assertEquals(300_000L, productDao.byId(productId).avgCostMilli);

        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(10), 400_000L, null)));
        // (24*300 + 10*400) / 34 = 11200/34 = 329.41176... kyat -> 329411 milli-kyat, truncated.
        ProductEntity afterSecond = productDao.byId(productId);
        assertEquals(329_411L, afterSecond.avgCostMilli);
        assertEquals(Qty.fromWhole(34), afterSecond.stockQtyMilli);

        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(6), 500_000L, null)));
        // Uses the truncated 329411 from the previous step, not the exact
        // 11200/34 fraction: 34*329411 + 6*500000 = 14,199,974,000 milli,
        // / 1000 for stored total-value, /40 qty = 354,999.35 -> 354999.
        // The drift from carrying a truncated average forward is expected —
        // see DESIGN.md §3.4.
        ProductEntity afterThird = productDao.byId(productId);
        assertEquals(354_999L, afterThird.avgCostMilli);
        assertEquals(Qty.fromWhole(40), afterThird.stockQtyMilli);
    }

    @Test
    public void postReceipt_balanceAfterMilliMatchesTheRunningSum() {
        long productId = insertProduct("Rice", false);

        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(24), 300_000L, null)));
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(10), 400_000L, null)));
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(6), 500_000L, null)));

        List<StockMovementEntity> movements = stockDao.movementsForProduct(productId);
        assertEquals(3, movements.size());
        assertEquals(Qty.fromWhole(24), movements.get(0).balanceAfterMilli);
        assertEquals(Qty.fromWhole(34), movements.get(1).balanceAfterMilli);
        assertEquals(Qty.fromWhole(40), movements.get(2).balanceAfterMilli);
    }

    /** Property test: recalculating from the ledger must reproduce whatever incremental posting already produced. */
    @Test
    public void recalculateStockUseCase_reproducesTheCacheExactly_forARandomSequenceOfReceipts() {
        long[] productIds = {
                insertProduct("A", false),
                insertProduct("B", false),
                insertProduct("C", false)
        };

        Random random = new Random(42);
        for (int i = 0; i < 40; i++) {
            long productId = productIds[random.nextInt(productIds.length)];
            long qtyWhole = 1 + random.nextInt(50);
            long costWhole = 1 + random.nextInt(1000);
            stockDao.postReceipt(newReceipt(),
                    List.of(newLine(productId, Qty.fromWhole(qtyWhole), costWhole * 1000L, null)));
        }

        Map<Long, long[]> incrementallyComputed = new HashMap<>();
        for (long productId : productIds) {
            ProductEntity product = productDao.byId(productId);
            incrementallyComputed.put(productId,
                    new long[] {product.stockQtyMilli, product.avgCostMilli});
        }

        new RecalculateStockUseCase(stockDao).recalculate();

        for (long productId : productIds) {
            ProductEntity product = productDao.byId(productId);
            long[] expected = incrementallyComputed.get(productId);
            assertEquals("qty mismatch for product " + productId,
                    expected[0], product.stockQtyMilli);
            assertEquals("avgCost mismatch for product " + productId,
                    expected[1], product.avgCostMilli);
        }
    }

    @Test
    public void postReceipt_isAtomic_forcedFailureMidPostLeavesNoPartialRows() {
        long productId = insertProduct("Rice", false);
        List<StockBatchEntity> lines = List.of(
                newLine(productId, Qty.fromWhole(10), 100_000L, null),
                newLine(productId, 0L, 100_000L, null)); // invalid: qty <= 0 forces failure on line 2

        assertThrows(IllegalArgumentException.class,
                () -> stockDao.postReceipt(newReceipt(), lines));

        assertTrue(stockDao.batchesForProduct(productId).isEmpty());
        assertTrue(stockDao.movementsForProduct(productId).isEmpty());
        assertTrue(stockDao.allReceipts().isEmpty());

        ProductEntity product = productDao.byId(productId);
        assertEquals(0L, product.stockQtyMilli);
        assertEquals(0L, product.avgCostMilli);
    }

    @Test
    public void postReceipt_rejectsATracksExpiryProductWithNoDate() {
        long productId = insertProduct("Yogurt", true);
        StockBatchEntity line = newLine(productId, Qty.fromWhole(5), 200_000L, null);

        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> stockDao.postReceipt(newReceipt(), List.of(line)));
        assertTrue(thrown.getMessage().contains("tracks expiry"));

        assertTrue(stockDao.batchesForProduct(productId).isEmpty());
        assertEquals(0L, productDao.byId(productId).stockQtyMilli);
    }

    @Test
    public void postAdjustment_eachReasonType_producesTheRightSignedMovement() {
        long productId = insertProduct("Bread", false);
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(100), 100_000L, null)));

        stockDao.postAdjustment(productId, null, -Qty.fromWhole(5), StockMovementEntity.TYPE_EXPIRED,
                "Past date", 9L, System.currentTimeMillis(), BUSINESS_DATE);
        stockDao.postAdjustment(productId, null, -Qty.fromWhole(3), StockMovementEntity.TYPE_DAMAGED,
                "Dropped box", 9L, System.currentTimeMillis(), BUSINESS_DATE);
        stockDao.postAdjustment(productId, null, -Qty.fromWhole(2), StockMovementEntity.TYPE_STAFF_USE,
                null, 9L, System.currentTimeMillis(), BUSINESS_DATE);
        stockDao.postAdjustment(productId, null, -Qty.fromWhole(1), StockMovementEntity.TYPE_MISSING,
                null, 9L, System.currentTimeMillis(), BUSINESS_DATE);
        stockDao.postAdjustment(productId, null, Qty.fromWhole(4), StockMovementEntity.TYPE_FOUND,
                "Recount", 9L, System.currentTimeMillis(), BUSINESS_DATE);

        Map<String, Long> qtyByType = new HashMap<>();
        for (StockMovementEntity movement : stockDao.movementsForProduct(productId)) {
            if (!StockMovementEntity.TYPE_RECEIVE.equals(movement.type)) {
                qtyByType.put(movement.type, movement.qtyMilli);
            }
        }
        assertEquals(Long.valueOf(-Qty.fromWhole(5)), qtyByType.get(StockMovementEntity.TYPE_EXPIRED));
        assertEquals(Long.valueOf(-Qty.fromWhole(3)), qtyByType.get(StockMovementEntity.TYPE_DAMAGED));
        assertEquals(Long.valueOf(-Qty.fromWhole(2)), qtyByType.get(StockMovementEntity.TYPE_STAFF_USE));
        assertEquals(Long.valueOf(-Qty.fromWhole(1)), qtyByType.get(StockMovementEntity.TYPE_MISSING));
        assertEquals(Long.valueOf(Qty.fromWhole(4)), qtyByType.get(StockMovementEntity.TYPE_FOUND));

        // 100 - 5 - 3 - 2 - 1 + 4 = 93
        assertEquals(Qty.fromWhole(93), productDao.byId(productId).stockQtyMilli);
    }

    @Test
    public void postAdjustment_withAnOwnerPickedBatch_decrementsThatBatchOnly() {
        long productId = insertProduct("Yogurt", true);
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(10), 300_000L, 20260901)));
        long batchId = stockDao.batchesForProduct(productId).get(0).id;

        stockDao.postAdjustment(productId, batchId, -Qty.fromWhole(3), StockMovementEntity.TYPE_EXPIRED,
                "Past date", 9L, System.currentTimeMillis(), BUSINESS_DATE);

        List<StockBatchEntity> batches = stockDao.batchesForProduct(productId);
        assertEquals(Qty.fromWhole(7), batches.get(0).qtyRemainingMilli);
        assertEquals(Qty.fromWhole(7), productDao.byId(productId).stockQtyMilli);

        List<StockMovementEntity> movements = movementsOfType(
                stockDao.movementsForProduct(productId), StockMovementEntity.TYPE_EXPIRED);
        assertEquals(1, movements.size());
        assertEquals(Long.valueOf(batchId), movements.get(0).batchId);
    }

    /**
     * The exact scenario DESIGN.md's stock-count section warns about: a
     * sale recorded while the count is open already moved stock correctly
     * on its own. Comparing the physical count against the session-start
     * snapshot instead of current reality would re-apply that same
     * movement a second time as spurious shrinkage.
     */
    @Test
    public void stockCount_snapshotsAtStart_saleMidCountIsNotDoubleCounted() {
        long productId = insertProduct("Rice", false);
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(100), 300_000L, null)));

        StockCountEntity count = stockDao.startCount(9L, System.currentTimeMillis(), BUSINESS_DATE);
        StockCountLineEntity line = lineForProduct(stockDao.linesForCount(count.id), productId);
        assertEquals(Qty.fromWhole(100), line.systemQtyMilli);

        // A sale happens while the count is open.
        SaleLineEntity saleLine = new SaleLineEntity(0, 0, 0, productId, "Rice",
                Qty.fromWhole(10), 500L, 5000L);
        saleDao.recordSale(newCompletedSale(5000L, 5000L), List.of(saleLine),
                List.of(newCashTender(5000L)));
        assertEquals(Qty.fromWhole(90), productDao.byId(productId).stockQtyMilli);

        // The owner physically counts the shelf and finds exactly what the
        // sale left behind — no real shrinkage.
        stockDao.recordCount(line.id, Qty.fromWhole(90), System.currentTimeMillis());

        StockCountEntity posted = stockDao.postCount(count.id, 9L, System.currentTimeMillis(), BUSINESS_DATE);
        assertEquals(StockCountEntity.STATUS_POSTED, posted.status);

        assertEquals(Qty.fromWhole(90), productDao.byId(productId).stockQtyMilli);
        assertTrue(movementsOfType(stockDao.movementsForProduct(productId),
                StockMovementEntity.TYPE_COUNT_CORRECTION).isEmpty());
    }

    /** Confirms the fix above doesn't just always skip corrections — a genuine discrepancy still posts. */
    @Test
    public void stockCount_appliesAGenuineVariance_whenNoSaleInterferes() {
        long productId = insertProduct("Rice", false);
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productId, Qty.fromWhole(100), 300_000L, null)));

        StockCountEntity count = stockDao.startCount(9L, System.currentTimeMillis(), BUSINESS_DATE);
        StockCountLineEntity line = lineForProduct(stockDao.linesForCount(count.id), productId);

        stockDao.recordCount(line.id, Qty.fromWhole(95), System.currentTimeMillis());
        stockDao.postCount(count.id, 9L, System.currentTimeMillis(), BUSINESS_DATE);

        assertEquals(Qty.fromWhole(95), productDao.byId(productId).stockQtyMilli);
        List<StockMovementEntity> corrections = movementsOfType(
                stockDao.movementsForProduct(productId), StockMovementEntity.TYPE_COUNT_CORRECTION);
        assertEquals(1, corrections.size());
        assertEquals(-Qty.fromWhole(5), corrections.get(0).qtyMilli);
    }

    @Test
    public void recalculateStockUseCase_reproducesCacheExactly_afterMixedMovementTypes() {
        long productA = insertProduct("A", false);
        long productB = insertProduct("B", true);

        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productA, Qty.fromWhole(50), 200_000L, null)));
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productB, Qty.fromWhole(30), 500_000L, 20260901)));
        stockDao.postReceipt(newReceipt(),
                List.of(newLine(productB, Qty.fromWhole(20), 600_000L, 20261001)));

        // Oversell A to exercise the batch-less negative-stock path too.
        saleDao.recordSale(newCompletedSale(60_000L, 60_000L),
                List.of(new SaleLineEntity(0, 0, 0, productA, "A", Qty.fromWhole(60), 1000L, 60_000L)),
                List.of(newCashTender(60_000L)));

        SaleEntity saleB = saleDao.recordSale(newCompletedSale(10_000L, 10_000L),
                List.of(new SaleLineEntity(0, 0, 0, productB, "B", Qty.fromWhole(10), 1000L, 10_000L)),
                List.of(newCashTender(10_000L)));
        saleDao.refund(saleB.id, 9L, "Customer return", System.currentTimeMillis(), BUSINESS_DATE);

        stockDao.postAdjustment(productA, null, Qty.fromWhole(5), StockMovementEntity.TYPE_FOUND,
                null, 9L, System.currentTimeMillis(), BUSINESS_DATE);
        stockDao.postAdjustment(productB, null, -Qty.fromWhole(3), StockMovementEntity.TYPE_DAMAGED,
                null, 9L, System.currentTimeMillis(), BUSINESS_DATE);

        StockCountEntity count = stockDao.startCount(9L, System.currentTimeMillis(), BUSINESS_DATE);
        StockCountLineEntity lineA = lineForProduct(stockDao.linesForCount(count.id), productA);
        long currentA = productDao.byId(productA).stockQtyMilli;
        stockDao.recordCount(lineA.id, currentA + Qty.fromWhole(2), System.currentTimeMillis());
        stockDao.postCount(count.id, 9L, System.currentTimeMillis(), BUSINESS_DATE);

        Map<Long, long[]> incrementallyComputed = new HashMap<>();
        for (long productId : new long[] {productA, productB}) {
            ProductEntity product = productDao.byId(productId);
            incrementallyComputed.put(productId,
                    new long[] {product.stockQtyMilli, product.avgCostMilli});
        }

        new RecalculateStockUseCase(stockDao).recalculate();

        for (long productId : new long[] {productA, productB}) {
            ProductEntity product = productDao.byId(productId);
            long[] expected = incrementallyComputed.get(productId);
            assertEquals("qty mismatch for product " + productId,
                    expected[0], product.stockQtyMilli);
            assertEquals("avgCost mismatch for product " + productId,
                    expected[1], product.avgCostMilli);
        }
    }

    private static SaleEntity newCompletedSale(long subtotal, long total) {
        return new SaleEntity(0, "uid-" + System.nanoTime(), "", 0, SaleEntity.STATUS_COMPLETED,
                null, 1L, System.currentTimeMillis(), BUSINESS_DATE, subtotal, 0L, total, null);
    }

    private static SaleTenderEntity newCashTender(long amount) {
        return new SaleTenderEntity(0, 0, SaleTenderEntity.METHOD_CASH, amount, amount, 0L, null);
    }

    private static StockCountLineEntity lineForProduct(List<StockCountLineEntity> lines, long productId) {
        for (StockCountLineEntity line : lines) {
            if (line.productId == productId) {
                return line;
            }
        }
        throw new AssertionError("No stock count line for product " + productId);
    }

    private static List<StockMovementEntity> movementsOfType(List<StockMovementEntity> movements,
                                                               String type) {
        List<StockMovementEntity> result = new ArrayList<>();
        for (StockMovementEntity movement : movements) {
            if (type.equals(movement.type)) {
                result.add(movement);
            }
        }
        return result;
    }

    private long insertProduct(String name, boolean tracksExpiry) {
        ProductEntity entity = new ProductEntity(0, "uid-" + System.nanoTime(), name,
                name.toLowerCase(java.util.Locale.ROOT), 0, null, "pcs", 1000L, tracksExpiry, 0L,
                0L, 0L, false, System.currentTimeMillis(), System.currentTimeMillis());
        return productDao.insert(entity);
    }

    private static StockBatchEntity newLine(long productId, long qtyMilli, long unitCostMilli,
                                             Integer expiryDate) {
        return new StockBatchEntity(0, "uid-" + System.nanoTime(), productId, expiryDate, qtyMilli,
                qtyMilli, unitCostMilli, System.currentTimeMillis(), BUSINESS_DATE, null);
    }

    private static GoodsReceiptEntity newReceipt() {
        return new GoodsReceiptEntity(0, "uid-" + System.nanoTime(), "Supplier A", 1L,
                System.currentTimeMillis(), BUSINESS_DATE, 0L, null);
    }
}
