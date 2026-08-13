package com.potential.pos.data.backup;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.dao.BackupDao;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.ProductEntity;
import com.potential.pos.data.entity.ReceivingDraftLineEntity;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.data.entity.SettingEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockCountEntity;
import com.potential.pos.data.entity.StockCountLineEntity;
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.data.entity.UserEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Collections;
import java.util.UUID;

/**
 * The full path — every table plus the shop QR, through {@link BackupDao}, {@link
 * BackupJsonCodec} and {@link BackupFormat} together — against two plain in-memory Room
 * databases. Exercises the same assumption the real restore relies on: an explicit non-zero id
 * on an {@code INTEGER PRIMARY KEY AUTOINCREMENT} column is honoured by {@code @Insert}, not
 * regenerated, which is what keeps cross-table references (e.g. {@code sale_line.sale_id})
 * correct after restore.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BackupRepositoryTest {

    private PotentialDatabase sourceDb;
    private PotentialDatabase destDb;

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        sourceDb = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries().build();
        destDb = Room.inMemoryDatabaseBuilder(context, PotentialDatabase.class)
                .allowMainThreadQueries().build();
    }

    @After
    public void tearDown() {
        sourceDb.close();
        destDb.close();
    }

    @Test
    public void roundTrip_unencrypted_everyTableAndShopQrSurvive() throws Exception {
        BackupTables source = sampleTables();
        sourceDb.backupDao().insertAll(source);

        BackupTables restored = exportThenDecode(source, null);
        destDb.backupDao().insertAll(restored);

        assertTablesMatch(source, destDb.backupDao().readAll());
        assertEquals(source.shopQrLabel, restored.shopQrLabel);
        assertArrayEquals(source.shopQrImage, restored.shopQrImage);
    }

    @Test
    public void roundTrip_encrypted_correctPassphrase_everyTableSurvives() throws Exception {
        BackupTables source = sampleTables();
        sourceDb.backupDao().insertAll(source);

        BackupTables restored = exportThenDecode(source, "correct horse battery staple".toCharArray());
        destDb.backupDao().insertAll(restored);

        assertTablesMatch(source, destDb.backupDao().readAll());
    }

    @Test
    public void checkSchemaVersion_currentVersion_accepted() throws Exception {
        BackupHeader header = new BackupHeader(BackupFormat.FORMAT_VERSION, false, "0.1.0", 1,
                PotentialDatabase.SCHEMA_VERSION, System.currentTimeMillis());
        BackupRepository.checkSchemaVersion(header);
    }

    @Test
    public void checkSchemaVersion_newerThanApp_refused() {
        BackupHeader header = new BackupHeader(BackupFormat.FORMAT_VERSION, false, "9.9.9", 99,
                PotentialDatabase.SCHEMA_VERSION + 1, System.currentTimeMillis());

        BackupNewerSchemaException thrown = assertThrows(BackupNewerSchemaException.class,
                () -> BackupRepository.checkSchemaVersion(header));
        assertEquals(PotentialDatabase.SCHEMA_VERSION + 1, thrown.backupSchemaVersion);
        assertEquals(PotentialDatabase.SCHEMA_VERSION, thrown.currentSchemaVersion);
    }

    @Test
    public void checkSchemaVersion_olderThanApp_refused() {
        BackupHeader header = new BackupHeader(BackupFormat.FORMAT_VERSION, false, "0.0.1", 1,
                PotentialDatabase.SCHEMA_VERSION - 1, System.currentTimeMillis());

        assertThrows(BackupUnsupportedSchemaException.class,
                () -> BackupRepository.checkSchemaVersion(header));
    }

    @Test
    public void previewCounts_readsRowCountsWithoutTouchingAnyDatabase() throws Exception {
        BackupTables source = sampleTables();
        sourceDb.backupDao().insertAll(source);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupHeader header = new BackupHeader(BackupFormat.FORMAT_VERSION, false, "0.1.0", 1,
                PotentialDatabase.SCHEMA_VERSION, System.currentTimeMillis());
        BackupRepository.export(sourceDb.backupDao(), source.shopQrLabel, source.shopQrImage,
                header, null, out);

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        BackupHeader readHeader = BackupFormat.readHeader(in);
        RestoreCounts counts = BackupRepository.previewCounts(in, readHeader, null);

        assertEquals(source.sales.size(), counts.salesCount);
        assertEquals(source.products.size(), counts.productsCount);
        assertEquals(source.stockMovements.size(), counts.stockMovementsCount);
        // destDb was never touched by a preview.
        assertEquals(0, destDb.backupDao().readAll().sales.size());
    }

    private BackupTables exportThenDecode(BackupTables source, char[] passphrase) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupHeader header = new BackupHeader(BackupFormat.FORMAT_VERSION, passphrase != null,
                "0.1.0", 1, PotentialDatabase.SCHEMA_VERSION, System.currentTimeMillis());
        BackupRepository.export(sourceDb.backupDao(), source.shopQrLabel, source.shopQrImage,
                header, passphrase, out);

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        BackupHeader readHeader = BackupFormat.readHeader(in);
        byte[] payload = BackupFormat.readPayload(in, readHeader, passphrase);
        return BackupJsonCodec.decode(payload);
    }

    private static void assertTablesMatch(BackupTables expected, BackupTables actual) {
        assertEquals(1, actual.sales.size());
        assertSaleEquals(expected.sales.get(0), actual.sales.get(0));

        assertEquals(1, actual.products.size());
        assertProductEquals(expected.products.get(0), actual.products.get(0));

        assertEquals(1, actual.stockBatches.size());
        assertStockBatchEquals(expected.stockBatches.get(0), actual.stockBatches.get(0));

        assertEquals(2, actual.stockMovements.size());
        assertStockMovementEquals(expected.stockMovements.get(0), actual.stockMovements.get(0));
        assertStockMovementEquals(expected.stockMovements.get(1), actual.stockMovements.get(1));

        assertEquals(1, actual.settings.size());
        assertEquals(1, actual.users.size());
        assertEquals(1, actual.saleLines.size());
        assertEquals(1, actual.saleTenders.size());
        assertEquals(1, actual.goodsReceipts.size());
        assertEquals(1, actual.receivingDraftLines.size());
        assertEquals(1, actual.stockCounts.size());
        assertEquals(1, actual.stockCountLines.size());
    }

    private static void assertSaleEquals(SaleEntity expected, SaleEntity actual) {
        assertEquals(expected.id, actual.id);
        assertEquals(expected.uid, actual.uid);
        assertEquals(expected.receiptNo, actual.receiptNo);
        assertEquals(expected.status, actual.status);
        assertEquals(expected.userId, actual.userId);
        assertEquals(expected.businessDate, actual.businessDate);
        assertEquals(expected.total, actual.total);
    }

    private static void assertProductEquals(ProductEntity expected, ProductEntity actual) {
        assertEquals(expected.id, actual.id);
        assertEquals(expected.uid, actual.uid);
        assertEquals(expected.name, actual.name);
        assertEquals(expected.barcode, actual.barcode);
        assertEquals(expected.price, actual.price);
        assertEquals(expected.stockQtyMilli, actual.stockQtyMilli);
        assertEquals(expected.avgCostMilli, actual.avgCostMilli);
        assertEquals(expected.archived, actual.archived);
    }

    private static void assertStockBatchEquals(StockBatchEntity expected, StockBatchEntity actual) {
        assertEquals(expected.id, actual.id);
        assertEquals(expected.productId, actual.productId);
        assertEquals(expected.expiryDate, actual.expiryDate);
        assertEquals(expected.qtyReceivedMilli, actual.qtyReceivedMilli);
        assertEquals(expected.qtyRemainingMilli, actual.qtyRemainingMilli);
        assertEquals(expected.receiptId, actual.receiptId);
    }

    private static void assertStockMovementEquals(StockMovementEntity expected, StockMovementEntity actual) {
        assertEquals(expected.id, actual.id);
        assertEquals(expected.productId, actual.productId);
        assertEquals(expected.batchId, actual.batchId);
        assertEquals(expected.type, actual.type);
        assertEquals(expected.qtyMilli, actual.qtyMilli);
        assertEquals(expected.balanceAfterMilli, actual.balanceAfterMilli);
        assertEquals(expected.refTable, actual.refTable);
        assertEquals(expected.refId, actual.refId);
    }

    private static BackupTables sampleTables() {
        String uid = UUID.randomUUID().toString();
        BackupTables tables = new BackupTables();

        tables.settings = Collections.singletonList(new SettingEntity("shop_name", "Min Thit Mart"));

        tables.users = Collections.singletonList(new UserEntity(1, uid, "owner", "The Owner",
                UserEntity.ROLE_OWNER, "hash", "salt", true, 1_000L));

        tables.products = Collections.singletonList(new ProductEntity(1, uid, "Milk Powder",
                "milk powder", 1, "8801234567890", "tin", 5000, false, 5000, 21000, 4000, false,
                1_000L, 1_000L));

        tables.sales = Collections.singletonList(new SaleEntity(1, uid, "20260811-0001", 1,
                SaleEntity.STATUS_COMPLETED, null, 1, 2_000L, 20260811, 5000, 0, 5000, null));

        tables.saleLines = Collections.singletonList(new SaleLineEntity(1, 1, 1, 1, "Milk Powder",
                3000, 5000, 15000));

        tables.saleTenders = Collections.singletonList(new SaleTenderEntity(1, 1,
                SaleTenderEntity.METHOD_CASH, 5000, 5000L, 0L, null));

        tables.goodsReceipts = Collections.singletonList(new GoodsReceiptEntity(1, uid, "PO-1", 1,
                3_000L, 20260811, 96000, "delivery note"));

        tables.stockBatches = Collections.singletonList(new StockBatchEntity(1, uid, 1, null,
                24000, 21000, 4000, 3_000L, 20260811, 1L));

        tables.stockMovements = java.util.Arrays.asList(
                new StockMovementEntity(1, uid, 1, 1L, StockMovementEntity.TYPE_RECEIVE, 24000,
                        24000, 4000L, "goods_receipt", 1L, 1, 3_000L, 20260811, null),
                new StockMovementEntity(2, uid, 1, 1L, StockMovementEntity.TYPE_SALE, -3000, 21000,
                        null, "sale", 1L, 1, 4_000L, 20260811, null));

        tables.receivingDraftLines = Collections.singletonList(new ReceivingDraftLineEntity(1, 1,
                6000, 4200, null, 5_000L));

        tables.stockCounts = Collections.singletonList(new StockCountEntity(1, uid, 6_000L, null,
                20260811, 1, StockCountEntity.STATUS_OPEN, StockCountEntity.SCOPE_ALL, null));

        tables.stockCountLines = Collections.singletonList(new StockCountLineEntity(1, 1, 1, 21000,
                null, null, null));

        tables.shopQrLabel = "KBZPay";
        tables.shopQrImage = new byte[] {1, 2, 3, 4, 5, 6, 7, 8};

        return tables;
    }
}
