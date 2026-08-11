package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.potential.pos.data.entity.ReceivingDraftLineEntity;

import java.util.List;

/**
 * The unposted goods-receiving basket. Entirely separate from {@link StockDao}
 * — nothing here is ever read by a posting transaction, so an abandoned
 * draft can never affect stock.
 */
@Dao
public interface ReceivingDraftDao {

    @Insert
    long insert(ReceivingDraftLineEntity line);

    @Query("SELECT * FROM receiving_draft_line ORDER BY created_at ASC, id ASC")
    List<ReceivingDraftLineEntity> getAll();

    @Query("DELETE FROM receiving_draft_line WHERE id = :id")
    void delete(long id);

    @Query("DELETE FROM receiving_draft_line")
    void clear();
}
