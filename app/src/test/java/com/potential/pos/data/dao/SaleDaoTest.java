package com.potential.pos.data.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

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
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.data.entity.UserEntity;
import com.potential.pos.money.Qty;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Runs against a plain in-memory Room database (no SQLCipher) — this
 * exercises {@link SaleDao#recordSale} itself, which is orthogonal to the
 * encryption wiring already verified manually on-device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SaleDaoTest {

    private static final int BUSINESS_DATE = 20260808;

    private PotentialDatabase database;
    private SaleDao saleDao;
    private StockDao stockDao;
    private ProductDao productDao;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        saleDao = database.saleDao();
        stockDao = database.stockDao();
        productDao = database.productDao();

        // historyForDate joins to `user` for the cashier's name, so every
        // sale built below (userId = 1L) and every refund (userId = 9L,
        // a different cashier processing the return) needs a matching row.
        database.userDao().insert(new UserEntity(1, "uid-cashier", "cashier", "Test Cashier",
                UserEntity.ROLE_STAFF, "hash", "salt", true, System.currentTimeMillis()));
        database.userDao().insert(new UserEntity(9, "uid-owner", "owner", "Test Owner",
                UserEntity.ROLE_OWNER, "hash", "salt", true, System.currentTimeMillis()));
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void saleRefundAndSecondSale_produceThreeDistinctReceiptNumbers() {
        SaleEntity sale1 = saleDao.recordSale(newSale(), List.of(newLine()), List.of(newTender()));
        SaleEntity refund = saleDao.recordSale(
                newRefund(sale1.id), List.of(newLine()), Collections.emptyList());
        SaleEntity sale2 = saleDao.recordSale(newSale(), List.of(newLine()), List.of(newTender()));

        Set<String> receiptNumbers = new HashSet<>();
        receiptNumbers.add(sale1.receiptNo);
        receiptNumbers.add(refund.receiptNo);
        receiptNumbers.add(sale2.receiptNo);
        assertEquals("expected three distinct receipt numbers, got " + receiptNumbers,
                3, receiptNumbers.size());

        assertEquals(BUSINESS_DATE + "-001", sale1.receiptNo);
        assertEquals(BUSINESS_DATE + "-002", refund.receiptNo);
        assertEquals(BUSINESS_DATE + "-003", sale2.receiptNo);
    }

    /**
     * The exact failure mode described in review: a counter derived from
     * {@code COUNT(*)} reuses a number the moment a row is missing. With two
     * sales recorded and the first deleted, {@code COUNT(*)} would read back
     * 1 and hand out sequence 2 again — a duplicate of the still-present
     * second sale's receipt number. Deriving from {@code MAX(receipt_seq)}
     * must not repeat that mistake.
     */
    @Test
    public void receiptSequenceIsNotReusedAfterARowIsDeleted() {
        SaleEntity sale1 = saleDao.recordSale(newSale(), List.of(newLine()), List.of(newTender()));
        SaleEntity sale2 = saleDao.recordSale(newSale(), List.of(newLine()), List.of(newTender()));

        database.getOpenHelper().getWritableDatabase()
                .execSQL("DELETE FROM sale WHERE id = " + sale1.id);

        SaleEntity sale3 = saleDao.recordSale(newSale(), List.of(newLine()), List.of(newTender()));

        assertNotEquals(sale2.receiptNo, sale3.receiptNo);
        assertEquals(BUSINESS_DATE + "-003", sale3.receiptNo);
    }

    @Test
    public void refund_negatesLinesAndTender_andFlipsOriginalToRefunded() {
        SaleEntity original = saleDao.recordSale(
                newSale(1000L, 1000L),
                List.of(new SaleLineEntity(0, 0, 0, 1L, "Rice", 2000L, 400L, 800L),
                        new SaleLineEntity(0, 0, 0, 2L, "Salt", 1000L, 200L, 200L)),
                List.of(newCashTender(1000L, 1000L, 0L)));

        SaleEntity refund = saleDao.refund(original.id, 9L, "Wrong item",
                System.currentTimeMillis(), BUSINESS_DATE);

        assertEquals(SaleEntity.STATUS_REFUND_OF, refund.status);
        assertEquals(Long.valueOf(original.id), refund.refundsSaleId);
        assertEquals(-original.subtotal, refund.subtotal);
        assertEquals(-original.roundingAdjustment, refund.roundingAdjustment);
        assertEquals(-original.total, refund.total);
        assertEquals("Wrong item", refund.note);
        assertNotEquals(original.receiptNo, refund.receiptNo);

        List<SaleLineEntity> originalLines = saleDao.linesForSale(original.id);
        List<SaleLineEntity> refundLines = saleDao.linesForSale(refund.id);
        assertEquals(originalLines.size(), refundLines.size());
        for (int i = 0; i < originalLines.size(); i++) {
            SaleLineEntity o = originalLines.get(i);
            SaleLineEntity r = refundLines.get(i);
            assertEquals(-o.qtyMilli, r.qtyMilli);
            assertEquals(o.unitPrice, r.unitPrice); // unit price never negated
            assertEquals(-o.lineTotal, r.lineTotal);
        }

        List<SaleTenderEntity> originalTenders = saleDao.tendersForSale(original.id);
        List<SaleTenderEntity> refundTenders = saleDao.tendersForSale(refund.id);
        assertEquals(1, refundTenders.size());
        SaleTenderEntity ot = originalTenders.get(0);
        SaleTenderEntity rt = refundTenders.get(0);
        assertEquals(ot.method, rt.method);
        assertEquals(-ot.amount, rt.amount);
        assertEquals(Long.valueOf(-ot.tenderedAmount), rt.tenderedAmount);
        assertEquals(Long.valueOf(-ot.changeAmount), rt.changeAmount);

        SaleEntity reloadedOriginal = saleDao.byId(original.id);
        assertEquals(SaleEntity.STATUS_REFUNDED, reloadedOriginal.status);
        // Nothing else about the original changes.
        assertEquals(original.subtotal, reloadedOriginal.subtotal);
        assertEquals(original.roundingAdjustment, reloadedOriginal.roundingAdjustment);
        assertEquals(original.total, reloadedOriginal.total);
        assertEquals(original.receiptNo, reloadedOriginal.receiptNo);
        assertEquals(original.userId, reloadedOriginal.userId);
    }

    @Test
    public void refund_cannotBeAppliedTwiceToTheSameSale() {
        SaleEntity original = saleDao.recordSale(newSale(1000L, 1000L),
                List.of(newLine()), List.of(newTender()));

        saleDao.refund(original.id, 9L, "First refund", System.currentTimeMillis(), BUSINESS_DATE);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> saleDao.refund(original.id, 9L, "Second attempt",
                        System.currentTimeMillis(), BUSINESS_DATE));
        assertTrue(thrown.getMessage().contains("REFUNDED"));
    }

    @Test
    public void refund_cannotBeAppliedToARefundRow() {
        SaleEntity original = saleDao.recordSale(newSale(1000L, 1000L),
                List.of(newLine()), List.of(newTender()));
        SaleEntity refund = saleDao.refund(original.id, 9L, "Refund it",
                System.currentTimeMillis(), BUSINESS_DATE);

        assertThrows(IllegalStateException.class,
                () -> saleDao.refund(refund.id, 9L, "Refund the refund?",
                        System.currentTimeMillis(), BUSINESS_DATE));
    }

    @Test
    public void refund_requiresANonEmptyNote() {
        SaleEntity original = saleDao.recordSale(newSale(1000L, 1000L),
                List.of(newLine()), List.of(newTender()));

        assertThrows(IllegalArgumentException.class,
                () -> saleDao.refund(original.id, 9L, "  ",
                        System.currentTimeMillis(), BUSINESS_DATE));
        assertThrows(IllegalArgumentException.class,
                () -> saleDao.refund(original.id, 9L, null,
                        System.currentTimeMillis(), BUSINESS_DATE));
    }

    @Test
    public void saleThenRefundThenSale_viaRealRefundMethod_produceThreeDistinctReceiptNumbers() {
        SaleEntity sale1 = saleDao.recordSale(newSale(1000L, 1000L),
                List.of(newLine()), List.of(newTender()));
        SaleEntity refund = saleDao.refund(sale1.id, 9L, "Customer return",
                System.currentTimeMillis(), BUSINESS_DATE);
        SaleEntity sale2 = saleDao.recordSale(newSale(1000L, 1000L),
                List.of(newLine()), List.of(newTender()));

        Set<String> receiptNumbers = new HashSet<>();
        receiptNumbers.add(sale1.receiptNo);
        receiptNumbers.add(refund.receiptNo);
        receiptNumbers.add(sale2.receiptNo);
        assertEquals("expected three distinct receipt numbers, got " + receiptNumbers,
                3, receiptNumbers.size());

        assertEquals(BUSINESS_DATE + "-001", sale1.receiptNo);
        assertEquals(BUSINESS_DATE + "-002", refund.receiptNo);
        assertEquals(BUSINESS_DATE + "-003", sale2.receiptNo);
    }

    @Test
    public void dailySummary_matchesUnderlyingRows_withRefundReducingNet() {
        SaleEntity saleA = saleDao.recordSale(newSale(1000L, 1000L),
                List.of(newLine()), List.of(newCashTender(1000L, 1000L, 0L)));
        saleDao.recordSale(newSale(2000L, 2000L),
                List.of(newLine()), List.of(newKpayTender(2000L, "TXN1")));
        saleDao.recordSale(newSale(500L, 500L),
                List.of(newLine()), List.of(newCashTender(500L, 500L, 0L)));

        saleDao.refund(saleA.id, 9L, "Customer changed mind",
                System.currentTimeMillis(), BUSINESS_DATE);

        DailySummary summary = saleDao.summaryForDate(BUSINESS_DATE, null);

        // Recompute independently from the underlying rows to prove the
        // aggregate query isn't just internally self-consistent by luck.
        List<SaleHistoryRow> rows = saleDao.historyForDate(BUSINESS_DATE, null);
        int expectedSaleCount = 0;
        long expectedCash = 0;
        long expectedDigital = 0;
        long expectedRefund = 0;
        for (SaleHistoryRow row : rows) {
            if (SaleEntity.STATUS_REFUND_OF.equals(row.sale.status)) {
                expectedRefund += -row.sale.total;
                continue;
            }
            expectedSaleCount++;
            for (SaleTenderEntity tender : saleDao.tendersForSale(row.sale.id)) {
                if (SaleTenderEntity.METHOD_CASH.equals(tender.method)) {
                    expectedCash += tender.amount;
                } else if (SaleTenderEntity.METHOD_KPAY.equals(tender.method)) {
                    expectedDigital += tender.amount;
                }
            }
        }

        assertEquals(expectedSaleCount, summary.saleCount);
        assertEquals(expectedCash, summary.cashTotal);
        assertEquals(expectedDigital, summary.digitalTotal);
        assertEquals(expectedRefund, summary.refundTotal);

        assertEquals(3, summary.saleCount);
        assertEquals(1500L, summary.cashTotal);
        assertEquals(2000L, summary.digitalTotal);
        assertEquals(1000L, summary.refundTotal);

        long grossReceived = summary.cashTotal + summary.digitalTotal;
        long net = grossReceived - summary.refundTotal;
        assertEquals(3500L, grossReceived);
        assertEquals(2500L, net);
    }

    @Test
    public void recordSale_spanningTwoBatches_writesTwoMovementsAndEmptiesTheFirst() {
        long productId = insertProduct("Rice", false);
        stockDao.postReceipt(newReceipt(),
                List.of(newBatchLine(productId, Qty.fromWhole(10), 300_000L, null)));
        stockDao.postReceipt(newReceipt(),
                List.of(newBatchLine(productId, Qty.fromWhole(10), 350_000L, null)));
        List<StockBatchEntity> batches = stockDao.batchesForProduct(productId);
        long firstBatchId = batches.get(0).id;
        long secondBatchId = batches.get(1).id;

        SaleLineEntity saleLine = new SaleLineEntity(0, 0, 0, productId, "Rice",
                Qty.fromWhole(15), 500L, 7500L);
        saleDao.recordSale(newSale(7500L, 7500L), List.of(saleLine),
                List.of(newCashTender(7500L, 7500L, 0L)));

        List<StockMovementEntity> saleMovements =
                movementsOfType(stockDao.movementsForProduct(productId), StockMovementEntity.TYPE_SALE);
        assertEquals(2, saleMovements.size());
        assertEquals(Long.valueOf(firstBatchId), saleMovements.get(0).batchId);
        assertEquals(-Qty.fromWhole(10), saleMovements.get(0).qtyMilli);
        assertEquals(Long.valueOf(secondBatchId), saleMovements.get(1).batchId);
        assertEquals(-Qty.fromWhole(5), saleMovements.get(1).qtyMilli);

        StockBatchEntity firstAfter = batchById(productId, firstBatchId);
        StockBatchEntity secondAfter = batchById(productId, secondBatchId);
        assertEquals(0L, firstAfter.qtyRemainingMilli);
        assertEquals(Qty.fromWhole(5), secondAfter.qtyRemainingMilli);

        assertEquals(Qty.fromWhole(5), productDao.byId(productId).stockQtyMilli);
    }

    @Test
    public void recordSale_fefoPicksSoonestExpiringBatch_notOldestReceived() {
        long productId = insertProduct("Yogurt", true);
        // Received first, but expires later.
        stockDao.postReceipt(newReceipt(),
                List.of(newBatchLine(productId, Qty.fromWhole(10), 300_000L, 20261231)));
        // Received second, but expires sooner — this is the one FEFO must pick.
        stockDao.postReceipt(newReceipt(),
                List.of(newBatchLine(productId, Qty.fromWhole(10), 300_000L, 20260901)));
        List<StockBatchEntity> batches = stockDao.batchesForProduct(productId);
        long receivedFirstBatchId = batches.get(0).id;
        long expiresSoonerBatchId = batches.get(1).id;

        SaleLineEntity saleLine = new SaleLineEntity(0, 0, 0, productId, "Yogurt",
                Qty.fromWhole(4), 500L, 2000L);
        saleDao.recordSale(newSale(2000L, 2000L), List.of(saleLine),
                List.of(newCashTender(2000L, 2000L, 0L)));

        List<StockMovementEntity> saleMovements =
                movementsOfType(stockDao.movementsForProduct(productId), StockMovementEntity.TYPE_SALE);
        assertEquals(1, saleMovements.size());
        assertEquals(Long.valueOf(expiresSoonerBatchId), saleMovements.get(0).batchId);

        assertEquals(Qty.fromWhole(10), batchById(productId, receivedFirstBatchId).qtyRemainingMilli);
        assertEquals(Qty.fromWhole(6), batchById(productId, expiresSoonerBatchId).qtyRemainingMilli);
    }

    @Test
    public void recordSale_exceedingAvailableStock_succeedsWithBatchlessMovementAndGoesNegative() {
        long productId = insertProduct("Milk", false);
        stockDao.postReceipt(newReceipt(),
                List.of(newBatchLine(productId, Qty.fromWhole(5), 500_000L, null)));

        SaleLineEntity saleLine = new SaleLineEntity(0, 0, 0, productId, "Milk",
                Qty.fromWhole(8), 700L, 5600L);
        SaleEntity recorded = saleDao.recordSale(newSale(5600L, 5600L), List.of(saleLine),
                List.of(newCashTender(5600L, 5600L, 0L)));
        assertTrue(recorded.id > 0);

        List<StockMovementEntity> saleMovements =
                movementsOfType(stockDao.movementsForProduct(productId), StockMovementEntity.TYPE_SALE);
        assertEquals(2, saleMovements.size());
        assertTrue(saleMovements.get(0).batchId != null);
        assertEquals(-Qty.fromWhole(5), saleMovements.get(0).qtyMilli);
        assertNull(saleMovements.get(1).batchId);
        assertEquals(-Qty.fromWhole(3), saleMovements.get(1).qtyMilli);

        assertEquals(-Qty.fromWhole(3), productDao.byId(productId).stockQtyMilli);
    }

    @Test
    public void refund_returnsStockToOriginatingBatch() {
        long productId = insertProduct("Soap", false);
        stockDao.postReceipt(newReceipt(),
                List.of(newBatchLine(productId, Qty.fromWhole(10), 200_000L, null)));
        long batchId = stockDao.batchesForProduct(productId).get(0).id;

        SaleLineEntity saleLine = new SaleLineEntity(0, 0, 0, productId, "Soap",
                Qty.fromWhole(4), 300L, 1200L);
        SaleEntity sale = saleDao.recordSale(newSale(1200L, 1200L), List.of(saleLine),
                List.of(newCashTender(1200L, 1200L, 0L)));
        assertEquals(Qty.fromWhole(6), batchById(productId, batchId).qtyRemainingMilli);

        saleDao.refund(sale.id, 9L, "Customer return", System.currentTimeMillis(), BUSINESS_DATE);

        assertEquals(Qty.fromWhole(10), batchById(productId, batchId).qtyRemainingMilli);

        List<StockMovementEntity> returnMovements = movementsOfType(
                stockDao.movementsForProduct(productId), StockMovementEntity.TYPE_SALE_RETURN);
        assertEquals(1, returnMovements.size());
        assertEquals(Qty.fromWhole(4), returnMovements.get(0).qtyMilli);
        assertEquals(Long.valueOf(batchId), returnMovements.get(0).batchId);

        assertEquals(Qty.fromWhole(10), productDao.byId(productId).stockQtyMilli);
    }

    private long insertProduct(String name, boolean tracksExpiry) {
        ProductEntity entity = new ProductEntity(0, "uid-" + System.nanoTime(), name,
                name.toLowerCase(java.util.Locale.ROOT), 0, null, "pcs", 1000L, tracksExpiry, 0L,
                0L, 0L, false, System.currentTimeMillis(), System.currentTimeMillis());
        return productDao.insert(entity);
    }

    private static StockBatchEntity newBatchLine(long productId, long qtyMilli, long unitCostMilli,
                                                  Integer expiryDate) {
        return new StockBatchEntity(0, "uid-" + System.nanoTime(), productId, expiryDate, qtyMilli,
                qtyMilli, unitCostMilli, System.currentTimeMillis(), BUSINESS_DATE, null);
    }

    private static GoodsReceiptEntity newReceipt() {
        return new GoodsReceiptEntity(0, "uid-" + System.nanoTime(), "Supplier A", 1L,
                System.currentTimeMillis(), BUSINESS_DATE, 0L, null);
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

    private StockBatchEntity batchById(long productId, long batchId) {
        for (StockBatchEntity batch : stockDao.batchesForProduct(productId)) {
            if (batch.id == batchId) {
                return batch;
            }
        }
        throw new AssertionError("Batch " + batchId + " not found for product " + productId);
    }

    private static SaleEntity newSale(long subtotal, long total) {
        return new SaleEntity(0, "uid-" + System.nanoTime(), "", 0, SaleEntity.STATUS_COMPLETED,
                null, 1L, System.currentTimeMillis(), BUSINESS_DATE, subtotal, 0L, total, null);
    }

    private static SaleTenderEntity newCashTender(long amount, long tendered, long change) {
        return new SaleTenderEntity(0, 0, SaleTenderEntity.METHOD_CASH, amount,
                tendered, change, null);
    }

    private static SaleTenderEntity newKpayTender(long amount, String reference) {
        return new SaleTenderEntity(0, 0, SaleTenderEntity.METHOD_KPAY, amount,
                null, null, reference);
    }

    private static SaleEntity newSale() {
        return new SaleEntity(0, "uid-" + System.nanoTime(), "", 0, SaleEntity.STATUS_COMPLETED,
                null, 1L, System.currentTimeMillis(), BUSINESS_DATE, 1000L, 0L, 1000L, null);
    }

    private static SaleEntity newRefund(long refundsSaleId) {
        return new SaleEntity(0, "uid-" + System.nanoTime(), "", 0, SaleEntity.STATUS_REFUND_OF,
                refundsSaleId, 1L, System.currentTimeMillis(), BUSINESS_DATE, -1000L, 0L, -1000L,
                "Customer return");
    }

    private static SaleLineEntity newLine() {
        return new SaleLineEntity(0, 0, 0, 1L, "Test product", 1000L, 1000L, 1000L);
    }

    private static SaleTenderEntity newTender() {
        return new SaleTenderEntity(0, 0, SaleTenderEntity.METHOD_CASH, 1000L, 1000L, 0L, null);
    }
}
