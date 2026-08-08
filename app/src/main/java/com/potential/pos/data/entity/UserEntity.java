package com.potential.pos.data.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Never hard-deleted — deactivate only. Old sales must still resolve to a
 * cashier name.
 */
@Entity(tableName = "user", indices = {@Index(value = "username", unique = true)})
public class UserEntity {

    public static final String ROLE_OWNER = "OWNER";
    public static final String ROLE_STAFF = "STAFF";

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uid;

    @NonNull
    public String username;

    @NonNull
    @ColumnInfo(name = "display_name")
    public String displayName;

    @NonNull
    public String role;

    @NonNull
    @ColumnInfo(name = "password_hash")
    public String passwordHash;

    @NonNull
    @ColumnInfo(name = "password_salt")
    public String passwordSalt;

    public boolean active;

    @ColumnInfo(name = "created_at")
    public long createdAt;

    public UserEntity(long id, @NonNull String uid, @NonNull String username,
                       @NonNull String displayName, @NonNull String role,
                       @NonNull String passwordHash, @NonNull String passwordSalt,
                       boolean active, long createdAt) {
        this.id = id;
        this.uid = uid;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
        this.passwordHash = passwordHash;
        this.passwordSalt = passwordSalt;
        this.active = active;
        this.createdAt = createdAt;
    }
}
