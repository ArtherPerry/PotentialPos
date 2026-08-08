package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Append-only. Never edit or delete a completed sale — a refund is a new
 * row with {@code status = REFUND_OF} and {@code refunds_sale_id} pointing
 * back at the original.
 */
@Entity(tableName = "sale", indices = {
        @Index(value = "receipt_no", unique = true),
        @Index(value = {"business_date", "receipt_seq"})
})
public class SaleEntity {

    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_REFUNDED = "REFUNDED";
    public static final String STATUS_REFUND_OF = "REFUND_OF";

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    /** Assigned inside the same transaction as the insert — see SaleDao. */
    @NonNull
    @ColumnInfo(name = "receipt_no")
    public String receiptNo;

    /**
     * The actual counter, unique per business date. {@code receipt_no} is
     * just {@code business_date + "-" + receipt_seq} formatted for display —
     * deriving the next value from {@code MAX(receipt_seq)} rather than
     * {@code COUNT(*)} means a deleted or otherwise missing row can never
     * cause a number to be reused.
     */
    @ColumnInfo(name = "receipt_seq")
    public int receiptSeq;

    @NonNull
    public String status;

    @Nullable
    @ColumnInfo(name = "refunds_sale_id")
    public Long refundsSaleId;

    @ColumnInfo(name = "user_id")
    public long userId;

    @ColumnInfo(name = "completed_at")
    public long completedAt;

    /** yyyyMMdd. All reporting queries use this, never completed_at. */
    @ColumnInfo(name = "business_date")
    public int businessDate;

    public long subtotal;

    @ColumnInfo(name = "rounding_adjustment")
    public long roundingAdjustment;

    public long total;

    @Nullable
    public String note;

    public SaleEntity(long id, @NonNull String uid, @NonNull String receiptNo, int receiptSeq,
                       @NonNull String status, @Nullable Long refundsSaleId, long userId,
                       long completedAt, int businessDate, long subtotal,
                       long roundingAdjustment, long total, @Nullable String note) {
        this.id = id;
        this.uid = uid;
        this.receiptNo = receiptNo;
        this.receiptSeq = receiptSeq;
        this.status = status;
        this.refundsSaleId = refundsSaleId;
        this.userId = userId;
        this.completedAt = completedAt;
        this.businessDate = businessDate;
        this.subtotal = subtotal;
        this.roundingAdjustment = roundingAdjustment;
        this.total = total;
        this.note = note;
    }
}
