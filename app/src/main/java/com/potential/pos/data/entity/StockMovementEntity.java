package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * The single source of truth for inventory — append-only. {@code
 * product.stock_qty_milli}/{@code avg_cost_milli} are caches maintained in
 * the same transaction as each insert; if they ever disagree with this
 * ledger, the ledger wins. See DESIGN.md §3.4 and {@code RecalculateStockUseCase}.
 */
@Entity(tableName = "stock_movement", indices = {@Index({"product_id", "created_at"})})
public class StockMovementEntity {

    public static final String TYPE_RECEIVE = "RECEIVE";
    public static final String TYPE_SALE = "SALE";
    public static final String TYPE_SALE_RETURN = "SALE_RETURN";
    public static final String TYPE_COUNT_CORRECTION = "COUNT_CORRECTION";

    /** Stock adjustment reasons — required, never buried in the note. Decreases. */
    public static final String TYPE_EXPIRED = "EXPIRED";
    public static final String TYPE_DAMAGED = "DAMAGED";
    public static final String TYPE_STAFF_USE = "STAFF_USE";
    public static final String TYPE_MISSING = "MISSING";
    /** Stock adjustment reason — the only increase. A count turned up stock written off in error. */
    public static final String TYPE_FOUND = "FOUND";

    /** Reserved for later phases — defined now so movement rows written today already fit the enum. */
    public static final String TYPE_OPENING = "OPENING";
    public static final String TYPE_PURCHASE_RETURN = "PURCHASE_RETURN";
    public static final String TYPE_SALE_VOID = "SALE_VOID";

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @ColumnInfo(name = "product_id")
    public long productId;

    @Nullable
    @ColumnInfo(name = "batch_id")
    public Long batchId;

    @NonNull
    public String type;

    /** Signed. Negative reduces stock. */
    @ColumnInfo(name = "qty_milli")
    public long qtyMilli;

    /** Running balance snapshot, computed in sequence at insert time — makes audit trivial. */
    @ColumnInfo(name = "balance_after_milli")
    public long balanceAfterMilli;

    /** Set on inbound movements. */
    @Nullable
    @ColumnInfo(name = "unit_cost_milli")
    public Long unitCostMilli;

    @Nullable
    @ColumnInfo(name = "ref_table")
    public String refTable;

    @Nullable
    @ColumnInfo(name = "ref_id")
    public Long refId;

    @ColumnInfo(name = "user_id")
    public long userId;

    @ColumnInfo(name = "created_at")
    public long createdAt;

    @ColumnInfo(name = "business_date")
    public int businessDate;

    @Nullable
    public String note;

    public StockMovementEntity(long id, @NonNull String uid, long productId, @Nullable Long batchId,
                                @NonNull String type, long qtyMilli, long balanceAfterMilli,
                                @Nullable Long unitCostMilli, @Nullable String refTable,
                                @Nullable Long refId, long userId, long createdAt, int businessDate,
                                @Nullable String note) {
        this.id = id;
        this.uid = uid;
        this.productId = productId;
        this.batchId = batchId;
        this.type = type;
        this.qtyMilli = qtyMilli;
        this.balanceAfterMilli = balanceAfterMilli;
        this.unitCostMilli = unitCostMilli;
        this.refTable = refTable;
        this.refId = refId;
        this.userId = userId;
        this.createdAt = createdAt;
        this.businessDate = businessDate;
        this.note = note;
    }
}
