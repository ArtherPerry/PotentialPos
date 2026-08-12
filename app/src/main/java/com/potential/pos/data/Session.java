package com.potential.pos.data;

import com.potential.pos.model.User;

/**
 * The logged-in user for the life of the process.
 *
 * <p>Static state is temporary. The real version outlives process death and
 * is written by the login screen only.
 *
 * <p><b>Main thread only.</b> Every read and write in this codebase happens on
 * the main thread — {@link #login} and {@link #logout} are only ever called
 * from a UI click handler or a repository callback (which are themselves
 * always delivered to the main thread), and every {@link #current()} read is
 * in an Activity's {@code onCreate} or a UI helper. {@code current} is
 * {@code volatile} to guard against a future background-thread read seeing a
 * stale value, not because such a read exists today — it doesn't, and adding
 * one would itself be a bug this class was never designed to support.
 */
public final class Session {

    private static volatile User current;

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