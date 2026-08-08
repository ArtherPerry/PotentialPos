package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * {@code product_name_snapshot} and {@code unit_price} are copied at sale
 * time, not joined from {@code product}. A report on last month must
 * reflect last month's name and price, not today's.
 */
@Entity(tableName = "sale_line", indices = {@Index("sale_id")})
public class SaleLineEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "sale_id")
    public long saleId;

    @ColumnInfo(name = "line_no")
    public int lineNo;

    @ColumnInfo(name = "product_id")
    public long productId;

    @NonNull
    @ColumnInfo(name = "product_name_snapshot")
    public String productNameSnapshot;

    @ColumnInfo(name = "qty_milli")
    public long qtyMilli;

    @ColumnInfo(name = "unit_price")
    public long unitPrice;

    @ColumnInfo(name = "line_total")
    public long lineTotal;

    public SaleLineEntity(long id, long saleId, int lineNo, long productId,
                           @NonNull String productNameSnapshot, long qtyMilli, long unitPrice,
                           long lineTotal) {
        this.id = id;
        this.saleId = saleId;
        this.lineNo = lineNo;
        this.productId = productId;
        this.productNameSnapshot = productNameSnapshot;
        this.qtyMilli = qtyMilli;
        this.unitPrice = unitPrice;
        this.lineTotal = lineTotal;
    }
}
