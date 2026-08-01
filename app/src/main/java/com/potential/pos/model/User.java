package com.potential.pos.model;

/** Placeholder user. Replaced by the Room entity when the database lands. */
public class User {

    public long id;
    public String username;
    public String displayName;
    public Role role;

    public User(long id, String username, String displayName, Role role) {
        this.id = id;
        this.username = username;
        this.displayName = displayName;
        this.role = role;
    }

    public boolean isOwner() {
        return role == Role.OWNER;
    }

    public enum Role {
        OWNER,
        STAFF
    }
}