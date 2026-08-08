package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.potential.pos.data.entity.ProductEntity;

import java.util.List;

@Dao
public interface ProductDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    long insert(ProductEntity product);

    @Update
    void update(ProductEntity product);

    @Query("SELECT * FROM product WHERE archived = 0 ORDER BY sort_order ASC")
    List<ProductEntity> active();

    @Query("SELECT * FROM product ORDER BY sort_order ASC")
    List<ProductEntity> all();

    @Query("SELECT * FROM product WHERE id = :id LIMIT 1")
    ProductEntity byId(long id);

    @Query("SELECT * FROM product WHERE barcode = :barcode LIMIT 1")
    ProductEntity byBarcode(String barcode);

    @Query("SELECT * FROM product WHERE (:includeArchived = 1 OR archived = 0) "
            + "AND search_key LIKE '%' || :query || '%' ORDER BY sort_order ASC")
    List<ProductEntity> search(String query, boolean includeArchived);

    @Query("UPDATE product SET archived = 1, updated_at = :updatedAt WHERE id = :id")
    void archive(long id, long updatedAt);

    @Query("SELECT COALESCE(MAX(sort_order), 0) FROM product")
    int maxSortOrder();
}
