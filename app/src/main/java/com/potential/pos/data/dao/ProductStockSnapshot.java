package com.potential.pos.data.dao;

import androidx.room.ColumnInfo;

/** The three product columns {@link StockDao#currentStock} needs mid-transaction. */
public class ProductStockSnapshot {

    @ColumnInfo(name = "stock_qty_milli")
    public long stockQtyMilli;

    @ColumnInfo(name = "avg_cost_milli")
    public long avgCostMilli;

    @ColumnInfo(name = "tracks_expiry")
    public boolean tracksExpiry;
}
