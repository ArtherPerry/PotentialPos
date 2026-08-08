package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Query;

import com.potential.pos.data.entity.SettingEntity;

import java.util.List;

@Dao
public interface SettingDao {

    @Query("SELECT * FROM setting WHERE `key` = :key LIMIT 1")
    SettingEntity get(String key);

    @Query("INSERT OR REPLACE INTO setting (`key`, `value`) VALUES (:key, :value)")
    void upsert(String key, String value);

    @Query("SELECT * FROM setting")
    List<SettingEntity> getAll();
}
