package com.potential.pos.data.entity;

import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * An unposted goods-receiving line. Deliberately separate from {@code
 * stock_batch}/{@code stock_movement} — an abandoned draft must never
 * affect stock quantities, so nothing here is read by anything except the
 * receiving screen itself and the post transaction that consumes it.
 */
@Entity(tableName = "receiving_draft_line")
public class ReceivingDraftLineEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "product_id")
    public long productId;

    @ColumnInfo(name = "qty_milli")
    public long qtyMilli;

    @ColumnInfo(name = "unit_cost_milli")
    public long unitCostMilli;

    @Nullable
    @ColumnInfo(name = "expiry_date")
    public Integer expiryDate;

    @ColumnInfo(name = "created_at")
    public long createdAt;

    public ReceivingDraftLineEntity(long id, long productId, long qtyMilli, long unitCostMilli,
                                     @Nullable Integer expiryDate, long createdAt) {
        this.id = id;
        this.productId = productId;
        this.qtyMilli = qtyMilli;
        this.unitCostMilli = unitCostMilli;
        this.expiryDate = expiryDate;
        this.createdAt = createdAt;
    }
}
