package com.potential.pos.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.dao.SaleDao;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.model.CartLine;
import com.potential.pos.model.Product;
import com.potential.pos.model.TenderDetails;
import com.potential.pos.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/**
 * Exercises {@link SaleRepository}'s package-private {@code recordSale} construction logic — the
 * exact call site AUDIT.md item 3 flagged as building {@link SaleEntity}/{@link SaleLineEntity}/
 * {@link SaleTenderEntity} positionally with no coverage. Runs against a plain in-memory Room
 * database, the same way {@code SaleDaoTest} does, so no executor, no SQLCipher/Keystore.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SaleRepositoryTest {

    private static final User CASHIER =
            new User(7L, "cashier", "Test Cashier", User.Role.STAFF, true);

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

    /**
     * The specific bug this whole refactor exists to prevent: subtotal, rounding adjustment and
     * total are three distinct values here on purpose, so a transposed pair of constructor
     * arguments would show up as a wrong number in this assertion, not just a compile pass.
     */
    @Test
    public void recordSale_cashTender_storesSubtotalRoundingAndTotalInTheRightColumns() {
        CartLine line = new CartLine(new Product(501L, "Rice", 1000L), 3000L);
        TenderDetails tender = new TenderDetails(TenderDetails.METHOD_CASH, 5000L, 200L, null);

        long saleId = SaleRepository.recordSale(saleDao, CASHIER, List.of(line),
                4750L, 50L, 4800L, tender);

        SaleEntity stored = saleDao.byId(saleId);
        assertEquals(4750L, stored.subtotal);
        assertEquals(50L, stored.roundingAdjustment);
        assertEquals(4800L, stored.total);
        assertEquals(SaleEntity.STATUS_COMPLETED, stored.status);
        assertEquals(CASHIER.id, stored.userId);
        assertNull(stored.refundsSaleId);
        assertTrue("business date should be a plausible yyyyMMdd value",
                stored.businessDate > 20200101);
    }

    @Test
    public void recordSale_cashTender_lineAndTenderFieldsLandInTheRightColumns() {
        CartLine line = new CartLine(new Product(501L, "Rice", 1000L), 3000L);
        TenderDetails tender = new TenderDetails(TenderDetails.METHOD_CASH, 5000L, 200L, null);

        long saleId = SaleRepository.recordSale(saleDao, CASHIER, List.of(line),
                4750L, 50L, 4800L, tender);

        List<SaleLineEntity> lines = saleDao.linesForSale(saleId);
        assertEquals(1, lines.size());
        SaleLineEntity storedLine = lines.get(0);
        assertEquals(501L, storedLine.productId);
        assertEquals("Rice", storedLine.productNameSnapshot);
        assertEquals(3000L, storedLine.qtyMilli);
        assertEquals(1000L, storedLine.unitPrice);
        assertEquals(line.lineTotal(), storedLine.lineTotal);
        assertEquals(1, storedLine.lineNo);

        List<SaleTenderEntity> tenders = saleDao.tendersForSale(saleId);
        assertEquals(1, tenders.size());
        SaleTenderEntity storedTender = tenders.get(0);
        assertEquals(TenderDetails.METHOD_CASH, storedTender.method);
        // The tender's amount is the sale total, not a value TenderDetails carries separately —
        // there is only ever one tender in this UI, so the two must agree.
        assertEquals(4800L, storedTender.amount);
        assertEquals(Long.valueOf(5000L), storedTender.tenderedAmount);
        assertEquals(Long.valueOf(200L), storedTender.changeAmount);
        assertNull(storedTender.reference);
    }

    /** Two lines with no field values in common, so a mix-up between them would be visible. */
    @Test
    public void recordSale_twoLines_eachKeepsItsOwnFieldsAndGetsItsOwnLineNumber() {
        CartLine rice = new CartLine(new Product(501L, "Rice", 1000L), 3000L);
        CartLine salt = new CartLine(new Product(502L, "Salt", 500L), 2000L);
        TenderDetails tender = new TenderDetails(TenderDetails.METHOD_CASH, 4000L, 0L, null);

        long saleId = SaleRepository.recordSale(saleDao, CASHIER, List.of(rice, salt),
                4000L, 0L, 4000L, tender);

        List<SaleLineEntity> lines = saleDao.linesForSale(saleId);
        assertEquals(2, lines.size());

        SaleLineEntity first = lines.get(0);
        assertEquals(501L, first.productId);
        assertEquals("Rice", first.productNameSnapshot);
        assertEquals(3000L, first.qtyMilli);
        assertEquals(1000L, first.unitPrice);
        assertEquals(1, first.lineNo);

        SaleLineEntity second = lines.get(1);
        assertEquals(502L, second.productId);
        assertEquals("Salt", second.productNameSnapshot);
        assertEquals(2000L, second.qtyMilli);
        assertEquals(500L, second.unitPrice);
        assertEquals(2, second.lineNo);
    }

    @Test
    public void recordSale_digitalTender_storesReferenceAndLeavesTenderedAndChangeNull() {
        CartLine line = new CartLine(new Product(501L, "Rice", 1000L), 3000L);
        TenderDetails tender = new TenderDetails(TenderDetails.METHOD_KPAY, null, null, "TXN-9001");

        long saleId = SaleRepository.recordSale(saleDao, CASHIER, List.of(line),
                3000L, 0L, 3000L, tender);

        SaleTenderEntity storedTender = saleDao.tendersForSale(saleId).get(0);
        assertEquals(TenderDetails.METHOD_KPAY, storedTender.method);
        assertEquals(3000L, storedTender.amount);
        assertNull(storedTender.tenderedAmount);
        assertNull(storedTender.changeAmount);
        assertEquals("TXN-9001", storedTender.reference);

        // Digital payments are never rounded — see CLAUDE.md.
        SaleEntity storedSale = saleDao.byId(saleId);
        assertEquals(0L, storedSale.roundingAdjustment);
    }
}
