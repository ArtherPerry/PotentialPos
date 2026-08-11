package com.potential.pos.data.entity;

import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * For tracks_expiry products, counting is at product level, not batch
 * level — the owner cannot realistically split a shelf count across
 * expiry batches. {@code StockCountDao.postCount} applies a positive
 * variance to the soonest-expiring batch and a negative one FEFO;
 * batch-level counting is a later refinement.
 */
@Entity(tableName = "stock_count_line", indices = {@Index("stock_count_id")})
public class StockCountLineEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "stock_count_id")
    public long stockCountId;

    @ColumnInfo(name = "product_id")
    public long productId;

    /** Snapshotted when the count starts — see the class note. */
    @ColumnInfo(name = "system_qty_milli")
    public long systemQtyMilli;

    @Nullable
    @ColumnInfo(name = "counted_qty_milli")
    public Long countedQtyMilli;

    @Nullable
    @ColumnInfo(name = "variance_milli")
    public Long varianceMilli;

    @Nullable
    @ColumnInfo(name = "counted_at")
    public Long countedAt;

    public StockCountLineEntity(long id, long stockCountId, long productId, long systemQtyMilli,
                                 @Nullable Long countedQtyMilli, @Nullable Long varianceMilli,
                                 @Nullable Long countedAt) {
        this.id = id;
        this.stockCountId = stockCountId;
        this.productId = productId;
        this.systemQtyMilli = systemQtyMilli;
        this.countedQtyMilli = countedQtyMilli;
        this.varianceMilli = varianceMilli;
        this.countedAt = countedAt;
    }
}
