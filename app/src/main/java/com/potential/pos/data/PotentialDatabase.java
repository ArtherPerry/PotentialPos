package com.potential.pos.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.potential.pos.data.dao.BackupDao;
import com.potential.pos.data.dao.ProductDao;
import com.potential.pos.data.dao.ReceivingDraftDao;
import com.potential.pos.data.dao.ReportDao;
import com.potential.pos.data.dao.SaleDao;
import com.potential.pos.data.dao.SettingDao;
import com.potential.pos.data.dao.StockDao;
import com.potential.pos.data.dao.UserDao;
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

import net.sqlcipher.database.SQLiteDatabase;
import net.sqlcipher.database.SupportFactory;

/**
 * SQLCipher-encrypted Room database. The passphrase comes from
 * {@link DatabaseKey} and is never hardcoded. No destructive migration
 * fallback, ever — a POS must never silently wipe its own data.
 */
@Database(
        entities = {
                SettingEntity.class,
                UserEntity.class,
                ProductEntity.class,
                SaleEntity.class,
                SaleLineEntity.class,
                SaleTenderEntity.class,
                StockBatchEntity.class,
                StockMovementEntity.class,
                GoodsReceiptEntity.class,
                ReceivingDraftLineEntity.class,
                StockCountEntity.class,
                StockCountLineEntity.class
        },
        version = 5,
        exportSchema = true)
public abstract class PotentialDatabase extends RoomDatabase {

    public static final String DB_NAME = "potential.db";

    /**
     * Kept in sync with {@code @Database(version = ...)} above by hand — Room's annotation value
     * isn't readable at runtime, and a backup file's header needs a plain int to compare against.
     *
     * <p>Bumping this makes real schema-5 backups restorable-older-than-current for the first
     * time — see the tripwire note on {@code BackupFormat}'s class doc before shipping the bump.
     */
    public static final int SCHEMA_VERSION = 5;

    private static volatile PotentialDatabase instance;

    public abstract SettingDao settingDao();

    public abstract UserDao userDao();

    public abstract ProductDao productDao();

    public abstract SaleDao saleDao();

    public abstract StockDao stockDao();

    public abstract ReceivingDraftDao receivingDraftDao();

    public abstract ReportDao reportDao();

    public abstract BackupDao backupDao();

    /** Adds the user, product, sale, sale_line and sale_tender tables. */
    static final androidx.room.migration.Migration MIGRATION_1_2 =
            new androidx.room.migration.Migration(1, 2) {
                @Override
                public void migrate(@NonNull SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `user` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`username` TEXT NOT NULL, "
                            + "`display_name` TEXT NOT NULL, "
                            + "`role` TEXT NOT NULL, "
                            + "`password_hash` TEXT NOT NULL, "
                            + "`password_salt` TEXT NOT NULL, "
                            + "`active` INTEGER NOT NULL, "
                            + "`created_at` INTEGER NOT NULL)");
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS "
                            + "`index_user_username` ON `user` (`username`)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `product` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`name` TEXT NOT NULL, "
                            + "`search_key` TEXT NOT NULL, "
                            + "`sort_order` INTEGER NOT NULL, "
                            + "`barcode` TEXT, "
                            + "`unit_label` TEXT NOT NULL, "
                            + "`price` INTEGER NOT NULL, "
                            + "`tracks_expiry` INTEGER NOT NULL, "
                            + "`reorder_level_milli` INTEGER NOT NULL, "
                            + "`archived` INTEGER NOT NULL, "
                            + "`created_at` INTEGER NOT NULL, "
                            + "`updated_at` INTEGER NOT NULL)");
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS "
                            + "`index_product_barcode` ON `product` (`barcode`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_product_search_key` ON `product` (`search_key`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_product_sort_order` ON `product` (`sort_order`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_product_archived` ON `product` (`archived`)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `sale` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`receipt_no` TEXT NOT NULL, "
                            + "`status` TEXT NOT NULL, "
                            + "`refunds_sale_id` INTEGER, "
                            + "`user_id` INTEGER NOT NULL, "
                            + "`completed_at` INTEGER NOT NULL, "
                            + "`business_date` INTEGER NOT NULL, "
                            + "`subtotal` INTEGER NOT NULL, "
                            + "`rounding_adjustment` INTEGER NOT NULL, "
                            + "`total` INTEGER NOT NULL, "
                            + "`note` TEXT)");
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS "
                            + "`index_sale_receipt_no` ON `sale` (`receipt_no`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_sale_business_date` ON `sale` (`business_date`)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `sale_line` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`sale_id` INTEGER NOT NULL, "
                            + "`line_no` INTEGER NOT NULL, "
                            + "`product_id` INTEGER NOT NULL, "
                            + "`product_name_snapshot` TEXT NOT NULL, "
                            + "`qty_milli` INTEGER NOT NULL, "
                            + "`unit_price` INTEGER NOT NULL, "
                            + "`line_total` INTEGER NOT NULL)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_sale_line_sale_id` ON `sale_line` (`sale_id`)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `sale_tender` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`sale_id` INTEGER NOT NULL, "
                            + "`method` TEXT NOT NULL, "
                            + "`amount` INTEGER NOT NULL, "
                            + "`tendered_amount` INTEGER, "
                            + "`change_amount` INTEGER, "
                            + "`reference` TEXT)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_sale_tender_sale_id` ON `sale_tender` (`sale_id`)");
                }
            };

    /**
     * Replaces the {@code sale.receipt_no}-derived counter with a real
     * {@code receipt_seq} column, indexed together with {@code business_date}.
     * Rebuilds the table (rather than {@code ALTER TABLE ... ADD COLUMN
     * ... DEFAULT}) so the resulting schema has no stray column default —
     * an {@code ADD COLUMN DEFAULT} sticks in SQLite's column definition
     * forever and trips Room's runtime schema validation, which expects no
     * default here.
     */
    static final androidx.room.migration.Migration MIGRATION_2_3 =
            new androidx.room.migration.Migration(2, 3) {
                @Override
                public void migrate(@NonNull SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `sale_new` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`receipt_no` TEXT NOT NULL, "
                            + "`receipt_seq` INTEGER NOT NULL, "
                            + "`status` TEXT NOT NULL, "
                            + "`refunds_sale_id` INTEGER, "
                            + "`user_id` INTEGER NOT NULL, "
                            + "`completed_at` INTEGER NOT NULL, "
                            + "`business_date` INTEGER NOT NULL, "
                            + "`subtotal` INTEGER NOT NULL, "
                            + "`rounding_adjustment` INTEGER NOT NULL, "
                            + "`total` INTEGER NOT NULL, "
                            + "`note` TEXT)");

                    db.execSQL("INSERT INTO `sale_new` "
                            + "(`id`, `uid`, `receipt_no`, `receipt_seq`, `status`, "
                            + "`refunds_sale_id`, `user_id`, `completed_at`, `business_date`, "
                            + "`subtotal`, `rounding_adjustment`, `total`, `note`) "
                            + "SELECT `id`, `uid`, `receipt_no`, "
                            + "CAST(SUBSTR(`receipt_no`, INSTR(`receipt_no`, '-') + 1) AS INTEGER), "
                            + "`status`, `refunds_sale_id`, `user_id`, `completed_at`, "
                            + "`business_date`, `subtotal`, `rounding_adjustment`, `total`, `note` "
                            + "FROM `sale`");

                    db.execSQL("DROP TABLE `sale`");
                    db.execSQL("ALTER TABLE `sale_new` RENAME TO `sale`");

                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS "
                            + "`index_sale_receipt_no` ON `sale` (`receipt_no`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_sale_business_date_receipt_seq` "
                            + "ON `sale` (`business_date`, `receipt_seq`)");
                }
            };

    /**
     * Adds goods receiving: {@code stock_batch}, {@code stock_movement},
     * {@code goods_receipt}, {@code receiving_draft_line}, and two new
     * {@code product} columns (rebuilding the table rather than {@code ADD
     * COLUMN DEFAULT} — see MIGRATION_2_3's note on why).
     */
    static final androidx.room.migration.Migration MIGRATION_3_4 =
            new androidx.room.migration.Migration(3, 4) {
                @Override
                public void migrate(@NonNull SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `product_new` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`name` TEXT NOT NULL, "
                            + "`search_key` TEXT NOT NULL, "
                            + "`sort_order` INTEGER NOT NULL, "
                            + "`barcode` TEXT, "
                            + "`unit_label` TEXT NOT NULL, "
                            + "`price` INTEGER NOT NULL, "
                            + "`tracks_expiry` INTEGER NOT NULL, "
                            + "`reorder_level_milli` INTEGER NOT NULL, "
                            + "`stock_qty_milli` INTEGER NOT NULL, "
                            + "`avg_cost_milli` INTEGER NOT NULL, "
                            + "`archived` INTEGER NOT NULL, "
                            + "`created_at` INTEGER NOT NULL, "
                            + "`updated_at` INTEGER NOT NULL)");

                    db.execSQL("INSERT INTO `product_new` "
                            + "(`id`, `uid`, `name`, `search_key`, `sort_order`, `barcode`, "
                            + "`unit_label`, `price`, `tracks_expiry`, `reorder_level_milli`, "
                            + "`stock_qty_milli`, `avg_cost_milli`, `archived`, `created_at`, "
                            + "`updated_at`) "
                            + "SELECT `id`, `uid`, `name`, `search_key`, `sort_order`, `barcode`, "
                            + "`unit_label`, `price`, `tracks_expiry`, `reorder_level_milli`, "
                            + "0, 0, `archived`, `created_at`, `updated_at` FROM `product`");

                    db.execSQL("DROP TABLE `product`");
                    db.execSQL("ALTER TABLE `product_new` RENAME TO `product`");

                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS "
                            + "`index_product_barcode` ON `product` (`barcode`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_product_search_key` ON `product` (`search_key`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_product_sort_order` ON `product` (`sort_order`)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_product_archived` ON `product` (`archived`)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `stock_batch` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`product_id` INTEGER NOT NULL, "
                            + "`expiry_date` INTEGER, "
                            + "`qty_received_milli` INTEGER NOT NULL, "
                            + "`qty_remaining_milli` INTEGER NOT NULL, "
                            + "`unit_cost_milli` INTEGER NOT NULL, "
                            + "`received_at` INTEGER NOT NULL, "
                            + "`business_date` INTEGER NOT NULL, "
                            + "`receipt_id` INTEGER)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_stock_batch_product_id_expiry_date` "
                            + "ON `stock_batch` (`product_id`, `expiry_date`)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `stock_movement` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`product_id` INTEGER NOT NULL, "
                            + "`batch_id` INTEGER, "
                            + "`type` TEXT NOT NULL, "
                            + "`qty_milli` INTEGER NOT NULL, "
                            + "`balance_after_milli` INTEGER NOT NULL, "
                            + "`unit_cost_milli` INTEGER, "
                            + "`ref_table` TEXT, "
                            + "`ref_id` INTEGER, "
                            + "`user_id` INTEGER NOT NULL, "
                            + "`created_at` INTEGER NOT NULL, "
                            + "`business_date` INTEGER NOT NULL, "
                            + "`note` TEXT)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_stock_movement_product_id_created_at` "
                            + "ON `stock_movement` (`product_id`, `created_at`)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `goods_receipt` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`reference` TEXT, "
                            + "`user_id` INTEGER NOT NULL, "
                            + "`received_at` INTEGER NOT NULL, "
                            + "`business_date` INTEGER NOT NULL, "
                            + "`total_cost` INTEGER NOT NULL, "
                            + "`note` TEXT)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `receiving_draft_line` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`product_id` INTEGER NOT NULL, "
                            + "`qty_milli` INTEGER NOT NULL, "
                            + "`unit_cost_milli` INTEGER NOT NULL, "
                            + "`expiry_date` INTEGER, "
                            + "`created_at` INTEGER NOT NULL)");
                }
            };

    /** Adds stock counting: {@code stock_count} and {@code stock_count_line}. */
    static final androidx.room.migration.Migration MIGRATION_4_5 =
            new androidx.room.migration.Migration(4, 5) {
                @Override
                public void migrate(@NonNull SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `stock_count` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`uid` TEXT NOT NULL, "
                            + "`started_at` INTEGER NOT NULL, "
                            + "`completed_at` INTEGER, "
                            + "`business_date` INTEGER NOT NULL, "
                            + "`user_id` INTEGER NOT NULL, "
                            + "`status` TEXT NOT NULL, "
                            + "`scope` TEXT NOT NULL, "
                            + "`note` TEXT)");

                    db.execSQL("CREATE TABLE IF NOT EXISTS `stock_count_line` ("
                            + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                            + "`stock_count_id` INTEGER NOT NULL, "
                            + "`product_id` INTEGER NOT NULL, "
                            + "`system_qty_milli` INTEGER NOT NULL, "
                            + "`counted_qty_milli` INTEGER, "
                            + "`variance_milli` INTEGER, "
                            + "`counted_at` INTEGER)");
                    db.execSQL("CREATE INDEX IF NOT EXISTS "
                            + "`index_stock_count_line_stock_count_id` "
                            + "ON `stock_count_line` (`stock_count_id`)");
                }
            };

    @NonNull
    public static PotentialDatabase getInstance(@NonNull Context context) throws DatabaseKeyException {
        PotentialDatabase result = instance;
        if (result != null) {
            return result;
        }
        synchronized (PotentialDatabase.class) {
            if (instance == null) {
                Context appContext = context.getApplicationContext();
                SQLiteDatabase.loadLibs(appContext);
                byte[] passphrase = DatabaseKey.getOrCreatePassphrase(appContext);
                SupportFactory factory = new SupportFactory(passphrase);
                instance = Room.databaseBuilder(appContext, PotentialDatabase.class, DB_NAME)
                        .openHelperFactory(factory)
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                        .build();
            }
            return instance;
        }
    }

    /**
     * Closes the current connection and forgets it, so the next {@link #getInstance} call
     * reopens whatever file is at {@link #DB_NAME}. Used only by restore, after the live file has
     * been atomically swapped for the newly-populated one — nothing else should ever need this.
     */
    public static synchronized void closeAndReset() {
        if (instance != null) {
            instance.close();
            instance = null;
        }
    }
}
