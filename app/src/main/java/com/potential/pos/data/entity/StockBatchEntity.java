package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * One row per delivery of a product. {@code expiry_date} is null only when
 * the product does not track expiry — see DESIGN.md §3.4. FEFO deduction
 * against {@code qty_remaining_milli} is I2; nothing consumes batches yet.
 */
@Entity(tableName = "stock_batch", indices = {@Index({"product_id", "expiry_date"})})
public class StockBatchEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @ColumnInfo(name = "product_id")
    public long productId;

    @Nullable
    @ColumnInfo(name = "expiry_date")
    public Integer expiryDate;

    @ColumnInfo(name = "qty_received_milli")
    public long qtyReceivedMilli;

    @ColumnInfo(name = "qty_remaining_milli")
    public long qtyRemainingMilli;

    @ColumnInfo(name = "unit_cost_milli")
    public long unitCostMilli;

    @ColumnInfo(name = "received_at")
    public long receivedAt;

    @ColumnInfo(name = "business_date")
    public int businessDate;

    /** The goods_receipt it arrived on. Nullable for future non-receiving sources (e.g. opening stock). */
    @Nullable
    @ColumnInfo(name = "receipt_id")
    public Long receiptId;

    public StockBatchEntity(long id, @NonNull String uid, long productId,
                             @Nullable Integer expiryDate, long qtyReceivedMilli,
                             long qtyRemainingMilli, long unitCostMilli, long receivedAt,
                             int businessDate, @Nullable Long receiptId) {
        this.id = id;
        this.uid = uid;
        this.productId = productId;
        this.expiryDate = expiryDate;
        this.qtyReceivedMilli = qtyReceivedMilli;
        this.qtyRemainingMilli = qtyRemainingMilli;
        this.unitCostMilli = unitCostMilli;
        this.receivedAt = receivedAt;
        this.businessDate = businessDate;
        this.receiptId = receiptId;
    }
}
