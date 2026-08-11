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
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.money.Qty;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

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

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        stockDao = database.stockDao();
        productDao = database.productDao();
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
