package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Reference data — archived, never hard-deleted. Historical sales copy the
 * name onto {@code sale_line.product_name_snapshot} so renaming a product
 * never changes a past receipt.
 */
@Entity(tableName = "product", indices = {
        @Index(value = "barcode", unique = true),
        @Index("search_key"),
        @Index("sort_order"),
        @Index("archived")
})
public class ProductEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @NonNull
    public String name;

    @NonNull
    @ColumnInfo(name = "search_key")
    public String searchKey;

    @ColumnInfo(name = "sort_order")
    public int sortOrder;

    @Nullable
    public String barcode;

    @NonNull
    @ColumnInfo(name = "unit_label")
    public String unitLabel;

    public long price;

    @ColumnInfo(name = "tracks_expiry")
    public boolean tracksExpiry;

    @ColumnInfo(name = "reorder_level_milli")
    public long reorderLevelMilli;

    public boolean archived;

    @ColumnInfo(name = "created_at")
    public long createdAt;

    @ColumnInfo(name = "updated_at")
    public long updatedAt;

    public ProductEntity(long id, @NonNull String uid, @NonNull String name,
                          @NonNull String searchKey, int sortOrder, @Nullable String barcode,
                          @NonNull String unitLabel, long price, boolean tracksExpiry,
                          long reorderLevelMilli, boolean archived, long createdAt,
                          long updatedAt) {
        this.id = id;
        this.uid = uid;
        this.name = name;
        this.searchKey = searchKey;
        this.sortOrder = sortOrder;
        this.barcode = barcode;
        this.unitLabel = unitLabel;
        this.price = price;
        this.tracksExpiry = tracksExpiry;
        this.reorderLevelMilli = reorderLevelMilli;
        this.archived = archived;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }
}
