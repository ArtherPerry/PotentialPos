package com.potential.pos.data.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.potential.pos.data.entity.UserEntity;

import java.util.List;

@Dao
public interface UserDao {

    @Insert
    long insert(UserEntity user);

    @Query("SELECT * FROM user WHERE username = :username LIMIT 1")
    UserEntity findByUsername(String username);

    @Query("SELECT * FROM user WHERE id = :id LIMIT 1")
    UserEntity findById(long id);

    @Query("SELECT * FROM user ORDER BY created_at ASC")
    List<UserEntity> getAll();

    @Query("UPDATE user SET active = :active WHERE id = :id")
    void setActive(long id, boolean active);

    @Query("UPDATE user SET display_name = :displayName, role = :role WHERE id = :id")
    void update(long id, String displayName, String role);

    @Query("UPDATE user SET password_hash = :hash, password_salt = :salt WHERE id = :id")
    void updatePassword(long id, String hash, String salt);

    @Query("SELECT COUNT(*) FROM user")
    int countAll();

    /** Used to guard against locking the shop out of its own inventory and reports. */
    @Query("SELECT COUNT(*) FROM user WHERE role = 'OWNER' AND active = 1")
    int countActiveOwners();
}
