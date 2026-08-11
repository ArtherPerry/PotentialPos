package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * A physical stocktake. {@code stock_count_line.system_qty_milli} is
 * snapshotted when the count starts, not when it posts — a sale made while
 * the owner is walking the shelves must not be double-counted as shrinkage.
 */
@Entity(tableName = "stock_count")
public class StockCountEntity {

    public static final String STATUS_OPEN = "OPEN";
    public static final String STATUS_POSTED = "POSTED";
    public static final String STATUS_ABANDONED = "ABANDONED";

    /** The only scope implemented — there are no categories yet. */
    public static final String SCOPE_ALL = "ALL";
    public static final String SCOPE_CATEGORY = "CATEGORY";

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @ColumnInfo(name = "started_at")
    public long startedAt;

    @Nullable
    @ColumnInfo(name = "completed_at")
    public Long completedAt;

    @ColumnInfo(name = "business_date")
    public int businessDate;

    @ColumnInfo(name = "user_id")
    public long userId;

    @NonNull
    public String status;

    @NonNull
    public String scope;

    @Nullable
    public String note;

    public StockCountEntity(long id, @NonNull String uid, long startedAt, @Nullable Long completedAt,
                             int businessDate, long userId, @NonNull String status,
                             @NonNull String scope, @Nullable String note) {
        this.id = id;
        this.uid = uid;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.businessDate = businessDate;
        this.userId = userId;
        this.status = status;
        this.scope = scope;
        this.note = note;
    }
}
