package com.potential.pos.data.dao;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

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

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries()
                .build();
        saleDao = database.saleDao();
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
