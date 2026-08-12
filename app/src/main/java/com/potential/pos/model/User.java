package com.potential.pos.model;

/** App-wide user model. {@link com.potential.pos.data.UserRepository} maps to/from the Room entity. */
public class User {

    public long id;
    public String username;
    public String displayName;
    public Role role;
    /** Never hard-deleted — old sales must still resolve to a cashier name. */
    public boolean active;

    public User(long id, String username, String displayName, Role role, boolean active) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
        this.active = active;
    }

    public boolean isOwner() {
        return role == Role.OWNER;
    }

    public enum Role {
        OWNER,
        STAFF
    }
}