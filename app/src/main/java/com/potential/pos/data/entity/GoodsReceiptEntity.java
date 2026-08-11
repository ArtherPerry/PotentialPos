package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * The posted basket from goods receiving. {@code reference} is free text,
 * not a supplier FK — stock arrives by many routes and forcing a supplier
 * is friction for nothing.
 */
@Entity(tableName = "goods_receipt")
public class GoodsReceiptEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @Nullable
    public String reference;

    @ColumnInfo(name = "user_id")
    public long userId;

    @ColumnInfo(name = "received_at")
    public long receivedAt;

    @ColumnInfo(name = "business_date")
    public int businessDate;

    @ColumnInfo(name = "total_cost")
    public long totalCost;

    @Nullable
    public String note;

    public GoodsReceiptEntity(long id, @NonNull String uid, @Nullable String reference, long userId,
                               long receivedAt, int businessDate, long totalCost,
                               @Nullable String note) {
        this.id = id;
        this.uid = uid;
        this.reference = reference;
        this.userId = userId;
        this.receivedAt = receivedAt;
        this.businessDate = businessDate;
        this.totalCost = totalCost;
        this.note = note;
    }
}
