package com.potential.pos.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.dao.StockDao;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.ProductEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.model.Product;
import com.potential.pos.model.ReceivingLine;
import com.potential.pos.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;
import java.util.Locale;

/**
 * Exercises {@link StockRepository}'s package-private {@code postReceipt} construction logic —
 * the exact call site AUDIT.md item 3 flagged as building {@link GoodsReceiptEntity}/
 * {@link StockBatchEntity} positionally with no coverage. Runs against a plain in-memory Room
 * database, the same way {@code SaleDaoTest} does, so no executor, no SQLCipher/Keystore.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StockRepositoryTest {

    private static final User OWNER =
            new User(3L, "owner", "Test Owner", User.Role.OWNER, true);

    private PotentialDatabase database;
    private StockDao stockDao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        stockDao = database.stockDao();
    }

    @After
    public void tearDown() {
        database.close();
    }

    private long insertProduct(String name, boolean tracksExpiry) {
        ProductEntity entity = new ProductEntity(0, "uid-" + System.nanoTime(), name,
                name.toLowerCase(Locale.ROOT), 0, null, "pcs", 1000L, tracksExpiry, 0L, 0L, 0L,
                false, System.currentTimeMillis(), System.currentTimeMillis());
        return database.productDao().insert(entity);
    }

    /**
     * The specific bug this whole refactor exists to prevent: reference and total cost are
     * distinct, identifiable values here on purpose, so a transposed constructor argument would
     * show up as a wrong value in this assertion, not just a compile pass.
     */
    @Test
    public void postReceipt_storesReceiptFieldsInTheRightColumns() {
        long productId = insertProduct("Rice", false);
        ReceivingLine line = new ReceivingLine(0, new Product(productId, "Rice", 1000L),
                10_000L, 300L, null);

        long receiptId = StockRepository.postReceipt(stockDao, OWNER, "Supplier A", List.of(line));

        GoodsReceiptEntity stored = receiptById(receiptId);
        assertEquals("Supplier A", stored.reference);
        assertEquals(OWNER.id, stored.userId);
        assertEquals(3000L, stored.totalCost); // 10 whole units (10_000 milli) * 300 Ks
        assertTrue("business date should be a plausible yyyyMMdd value",
                stored.businessDate > 20200101);
    }

    @Test
    public void postReceipt_nullReference_isStoredAsNullNotEmptyString() {
        long productId = insertProduct("Rice", false);
        ReceivingLine line = new ReceivingLine(0, new Product(productId, "Rice", 1000L),
                10_000L, 300L, null);

        long receiptId = StockRepository.postReceipt(stockDao, OWNER, null, List.of(line));

        assertNull(receiptById(receiptId).reference);
    }

    @Test
    public void postReceipt_lineFieldsLandInTheRightColumns() {
        long productId = insertProduct("Yogurt", true);
        ReceivingLine line = new ReceivingLine(0, new Product(productId, "Yogurt", 800L),
                5_000L, 250L, 20261231);

        long receiptId = StockRepository.postReceipt(stockDao, OWNER, "Ref-1", List.of(line));

        List<StockBatchEntity> batches = stockDao.batchesForProduct(productId);
        assertEquals(1, batches.size());
        StockBatchEntity batch = batches.get(0);
        assertEquals(productId, batch.productId);
        assertEquals(Integer.valueOf(20261231), batch.expiryDate);
        assertEquals(5_000L, batch.qtyReceivedMilli);
        assertEquals(5_000L, batch.qtyRemainingMilli);
        assertEquals(250_000L, batch.unitCostMilli); // 250 whole Ks -> milli-kyat
        assertEquals(Long.valueOf(receiptId), batch.receiptId);
    }

    /** Two lines for different products, no field values in common, so a mix-up would be visible. */
    @Test
    public void postReceipt_twoLinesForDifferentProducts_eachKeepsItsOwnFields() {
        long riceId = insertProduct("Rice", false);
        long saltId = insertProduct("Salt", false);
        ReceivingLine riceLine = new ReceivingLine(0, new Product(riceId, "Rice", 1000L),
                10_000L, 300L, null);
        ReceivingLine saltLine = new ReceivingLine(0, new Product(saltId, "Salt", 500L),
                4_000L, 150L, null);

        long receiptId = StockRepository.postReceipt(stockDao, OWNER, "Ref-2",
                List.of(riceLine, saltLine));

        StockBatchEntity riceBatch = stockDao.batchesForProduct(riceId).get(0);
        assertEquals(10_000L, riceBatch.qtyReceivedMilli);
        assertEquals(300_000L, riceBatch.unitCostMilli);
        assertEquals(Long.valueOf(receiptId), riceBatch.receiptId);

        StockBatchEntity saltBatch = stockDao.batchesForProduct(saltId).get(0);
        assertEquals(4_000L, saltBatch.qtyReceivedMilli);
        assertEquals(150_000L, saltBatch.unitCostMilli);
        assertEquals(Long.valueOf(receiptId), saltBatch.receiptId);

        GoodsReceiptEntity receipt = receiptById(receiptId);
        assertEquals(3000L + 600L, receipt.totalCost); // (10 * 300) + (4 * 150)
    }

    private GoodsReceiptEntity receiptById(long receiptId) {
        for (GoodsReceiptEntity receipt : stockDao.allReceipts()) {
            if (receipt.id == receiptId) {
                return receipt;
            }
        }
        throw new AssertionError("Receipt " + receiptId + " not found");
    }
}
