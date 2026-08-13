package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import com.potential.pos.data.backup.BackupTables;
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

import java.util.List;

/**
 * Full-table reads and writes for every entity, used only by backup export/restore. Other DAOs
 * expose narrower, purpose-built queries; this one exists solely so a backup can see the whole
 * database at once.
 */
@Dao
public abstract class BackupDao {

    @Query("SELECT * FROM setting")
    abstract List<SettingEntity> allSettings();

    @Query("SELECT * FROM user")
    abstract List<UserEntity> allUsers();

    @Query("SELECT * FROM product")
    abstract List<ProductEntity> allProducts();

    @Query("SELECT * FROM sale")
    abstract List<SaleEntity> allSales();

    @Query("SELECT * FROM sale_line")
    abstract List<SaleLineEntity> allSaleLines();

    @Query("SELECT * FROM sale_tender")
    abstract List<SaleTenderEntity> allSaleTenders();

    @Query("SELECT * FROM goods_receipt")
    abstract List<GoodsReceiptEntity> allGoodsReceipts();

    @Query("SELECT * FROM stock_batch")
    abstract List<StockBatchEntity> allStockBatches();

    @Query("SELECT * FROM stock_movement")
    abstract List<StockMovementEntity> allStockMovements();

    @Query("SELECT * FROM receiving_draft_line")
    abstract List<ReceivingDraftLineEntity> allReceivingDraftLines();

    @Query("SELECT * FROM stock_count")
    abstract List<StockCountEntity> allStockCounts();

    @Query("SELECT * FROM stock_count_line")
    abstract List<StockCountLineEntity> allStockCountLines();

    @Insert
    abstract void insertSettings(List<SettingEntity> rows);

    @Insert
    abstract void insertUsers(List<UserEntity> rows);

    @Insert
    abstract void insertProducts(List<ProductEntity> rows);

    @Insert
    abstract void insertSales(List<SaleEntity> rows);

    @Insert
    abstract void insertSaleLines(List<SaleLineEntity> rows);

    @Insert
    abstract void insertSaleTenders(List<SaleTenderEntity> rows);

    @Insert
    abstract void insertGoodsReceipts(List<GoodsReceiptEntity> rows);

    @Insert
    abstract void insertStockBatches(List<StockBatchEntity> rows);

    @Insert
    abstract void insertStockMovements(List<StockMovementEntity> rows);

    @Insert
    abstract void insertReceivingDraftLines(List<ReceivingDraftLineEntity> rows);

    @Insert
    abstract void insertStockCounts(List<StockCountEntity> rows);

    @Insert
    abstract void insertStockCountLines(List<StockCountLineEntity> rows);

    /** Every table's rows, for export. Does not include the shop QR — that lives outside Room. */
    @Transaction
    public BackupTables readAll() {
        BackupTables tables = new BackupTables();
        tables.settings = allSettings();
        tables.users = allUsers();
        tables.products = allProducts();
        tables.sales = allSales();
        tables.saleLines = allSaleLines();
        tables.saleTenders = allSaleTenders();
        tables.goodsReceipts = allGoodsReceipts();
        tables.stockBatches = allStockBatches();
        tables.stockMovements = allStockMovements();
        tables.receivingDraftLines = allReceivingDraftLines();
        tables.stockCounts = allStockCounts();
        tables.stockCountLines = allStockCountLines();
        return tables;
    }

    /**
     * Inserts every row from a restored backup, in FK-safe order. Rows keep the ids they were
     * exported with — Room's {@code @Insert} uses an explicit non-zero id on an
     * {@code INTEGER PRIMARY KEY} column as-is rather than autogenerating a new one, which is
     * what lets cross-table references (e.g. {@code sale_line.sale_id}) still resolve correctly
     * after restore. Called only against a freshly created, empty database.
     */
    @Transaction
    public void insertAll(BackupTables tables) {
        insertSettings(tables.settings);
        insertUsers(tables.users);
        insertProducts(tables.products);
        insertSales(tables.sales);
        insertSaleLines(tables.saleLines);
        insertSaleTenders(tables.saleTenders);
        insertGoodsReceipts(tables.goodsReceipts);
        insertStockBatches(tables.stockBatches);
        insertStockMovements(tables.stockMovements);
        insertReceivingDraftLines(tables.receivingDraftLines);
        insertStockCounts(tables.stockCounts);
        insertStockCountLines(tables.stockCountLines);
    }
}
