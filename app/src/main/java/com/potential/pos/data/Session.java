package com.potential.pos.data;

import com.potential.pos.model.User;

/**
 * The logged-in user for the life of the process.
 *
 * <p>Static state is temporary. The real version outlives process death and
 * is written by the login screen only.
 */
public final class Session {

    private static User current;

    private Session() {
    }

    public static void login(User user) {
        current = user;
    }

    public static void logout() {
        current = null;
    }

    public static User current() {
        return current;
    }

    public static boolean isLoggedIn() {
        return current != null;
    }

    public static boolean isOwner() {
        return current != null && current.isOwner();
    }
}