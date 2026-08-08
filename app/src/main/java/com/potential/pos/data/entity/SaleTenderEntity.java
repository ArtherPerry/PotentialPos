package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * A sale has many tender rows, not one. v1's UI offers a single tender per
 * sale, but the schema already allows a split cash/KPay basket with no
 * migration needed later.
 */
@Entity(tableName = "sale_tender", indices = {@Index("sale_id")})
public class SaleTenderEntity {

    public static final String METHOD_CASH = "CASH";
    public static final String METHOD_KPAY = "KPAY";

    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "sale_id")
    public long saleId;

    @NonNull
    public String method;

    public long amount;

    @Nullable
    @ColumnInfo(name = "tendered_amount")
    public Long tenderedAmount;

    @Nullable
    @ColumnInfo(name = "change_amount")
    public Long changeAmount;

    @Nullable
    public String reference;

    public SaleTenderEntity(long id, long saleId, @NonNull String method, long amount,
                             @Nullable Long tenderedAmount, @Nullable Long changeAmount,
                             @Nullable String reference) {
        this.id = id;
        this.saleId = saleId;
        this.method = method;
        this.amount = amount;
        this.tenderedAmount = tenderedAmount;
        this.changeAmount = changeAmount;
        this.reference = reference;
    }
}
