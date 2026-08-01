package com.potential.pos.data;

import com.potential.pos.model.User;

import java.util.ArrayList;
import java.util.List;

/**
 * In-memory users for prototyping. Replaced by a Room DAO with hashed
 * passwords.
 *
 * <p>Passwords are plaintext here purely so the prototype runs. This class is
 * deleted before anything ships — see DESIGN.md section 5.2.
 */
public final class UserStore {

    private static final List<User> USERS = new ArrayList<>();
    private static final List<String> PASSWORDS = new ArrayList<>();

    static {
        add(new User(1, "owner", "Sithu", User.Role.OWNER), "owner123");
        add(new User(2, "staff1", "Ma Thida", User.Role.STAFF), "staff123");
        add(new User(3, "staff2", "Ko Aung", User.Role.STAFF), "staff123");
    }

    private UserStore() {
    }

    private static void add(User user, String password) {
        USERS.add(user);
        PASSWORDS.add(password);
    }

    /** Returns the matching user, or null if the credentials are wrong. */
    public static User authenticate(String username, String password) {
        if (username == null || password == null) {
            return null;
        }
        String u = username.trim();
        for (int i = 0; i < USERS.size(); i++) {
            if (USERS.get(i).username.equalsIgnoreCase(u)
                    && PASSWORDS.get(i).equals(password)) {
                return USERS.get(i);
            }
        }
        return null;
    }
}