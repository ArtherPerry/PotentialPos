package com.potential.pos.data.dao;

import androidx.room.ColumnInfo;

/** Just enough to snapshot a stock count line when a count starts. */
public class ProductIdAndQty {

    public long id;

    @ColumnInfo(name = "stock_qty_milli")
    public long stockQtyMilli;
}
