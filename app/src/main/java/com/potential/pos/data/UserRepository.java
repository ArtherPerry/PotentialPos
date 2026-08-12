package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.UserDao;
import com.potential.pos.data.entity.UserEntity;
import com.potential.pos.data.security.PasswordHasher;
import com.potential.pos.model.User;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * All Room access happens on a single background thread; results (or
 * failures) are delivered back on the main thread. See SettingRepository
 * for the pattern this follows.
 *
 * <p>Callers get back {@link User}, the existing app-wide model, not the
 * Room entity — Session and the rest of the app are untouched by this step.
 *
 * <p>Every public method here is a thin executor wrapper around a
 * package-private static twin that takes a {@link UserDao} directly. That
 * split is what lets a test exercise the actual business rules — duplicate
 * usernames, the last-active-owner protections, password hashing — against
 * a plain in-memory database, with no executor, no {@code Context}, and no
 * SQLCipher/Keystore involved. See {@code SaleRepository}/{@code
 * StockRepository} for the same pattern.
 */
public final class UserRepository {

    public interface Callback<T> {
        void onResult(T result);
    }

    public interface FailureCallback {
        void onError(Exception e);
    }

    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Context appContext;

    public UserRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void authenticate(String username, String password, @NonNull Callback<User> callback,
                              @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> authenticate(dao(), username, password), callback, onError));
    }

    /** A deactivated user's credentials are never checked — the account simply cannot sign in. */
    static User authenticate(UserDao dao, String username, String password) {
        if (username == null || password == null) {
            return null;
        }
        UserEntity entity = dao.findByUsername(normalizeUsername(username));
        if (entity == null || !entity.active) {
            return null;
        }
        char[] passwordChars = password.toCharArray();
        try {
            boolean matches = PasswordHasher.matches(
                    passwordChars, entity.passwordHash, entity.passwordSalt);
            return matches ? toModel(entity) : null;
        } finally {
            Arrays.fill(passwordChars, '\0');
        }
    }

    public void create(String username, String displayName, User.Role role, String password,
                        @NonNull Callback<User> callback, @Nullable FailureCallback onError) {
        executor.execute(() ->
                run(() -> create(dao(), username, displayName, role, password), callback, onError));
    }

    /**
     * Username is normalized to lowercase with whitespace stripped before the uniqueness check
     * and the insert, so two spellings of the same name can never collide, and never disagree
     * about which one is actually stored. The password minimum length is enforced inside
     * {@link PasswordHasher#hash} — never stored or logged in plaintext.
     */
    static User create(UserDao dao, String username, String displayName, User.Role role,
                        String password) {
        String normalized = normalizeUsername(username);
        if (dao.findByUsername(normalized) != null) {
            throw new IllegalStateException("Username \"" + normalized + "\" is already in use");
        }
        char[] passwordChars = password.toCharArray();
        UserEntity entity;
        try {
            PasswordHasher.Hash hash = PasswordHasher.hash(passwordChars);
            entity = new UserEntity(0, UUID.randomUUID().toString(), normalized,
                    displayName.trim(), role.name(), hash.hash, hash.salt, true,
                    System.currentTimeMillis());
        } finally {
            Arrays.fill(passwordChars, '\0');
        }
        long id = dao.insert(entity);
        entity.id = id;
        return toModel(entity);
    }

    /** Every user, active or not — inactive accounts are never deleted, only hidden by the UI. */
    public void list(@NonNull Callback<List<User>> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> list(dao()), callback, onError));
    }

    static List<User> list(UserDao dao) {
        List<UserEntity> entities = dao.getAll();
        List<User> users = new ArrayList<>(entities.size());
        for (UserEntity entity : entities) {
            users.add(toModel(entity));
        }
        return users;
    }

    /** Loads one user by id, for the edit screen. */
    public void byId(long id, @NonNull Callback<User> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> toModel(dao().findById(id)), callback, onError));
    }

    /**
     * Edits display name and role. Username is immutable — it identifies the account, and old
     * sales reference the user id, not the display name.
     *
     * <p>Demoting the last active OWNER to STAFF would lock the shop out of its own inventory
     * and reports with no recovery path, so it is rejected here rather than left to the UI.
     */
    public void update(long userId, String displayName, User.Role role,
                        @NonNull Callback<User> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> update(dao(), userId, displayName, role), callback, onError));
    }

    static User update(UserDao dao, long userId, String displayName, User.Role role) {
        UserEntity existing = dao.findById(userId);
        if (existing == null) {
            throw new IllegalStateException("User not found: " + userId);
        }
        if (existing.active && UserEntity.ROLE_OWNER.equals(existing.role)
                && role == User.Role.STAFF && dao.countActiveOwners() <= 1) {
            throw new IllegalStateException("Cannot demote the last active owner");
        }
        dao.update(userId, displayName.trim(), role.name());
        return toModel(dao.findById(userId));
    }

    /**
     * Activates or deactivates a user. Two things are rejected, both because they would lock
     * the shop out of its own inventory and reports with no recovery path: deactivating the
     * last active OWNER, and a user deactivating the account they are currently logged in as.
     */
    public void setActive(long userId, boolean active, long actingUserId,
                           @Nullable Callback<Void> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            setActive(dao(), userId, active, actingUserId);
            return null;
        }, callback, onError));
    }

    static void setActive(UserDao dao, long userId, boolean active, long actingUserId) {
        if (!active) {
            if (userId == actingUserId) {
                throw new IllegalStateException(
                        "Cannot deactivate the account you are logged in as");
            }
            UserEntity existing = dao.findById(userId);
            if (existing != null && existing.active && UserEntity.ROLE_OWNER.equals(existing.role)
                    && dao.countActiveOwners() <= 1) {
                throw new IllegalStateException("Cannot deactivate the last active owner");
            }
        }
        dao.setActive(userId, active);
    }

    /**
     * Sets a new password directly — this is a reset, not a recovery. Nothing about the old
     * password is read or checked first; the owner can set a new one and log in as that user.
     * Rejects passwords under {@link PasswordHasher#MIN_PASSWORD_LENGTH} characters.
     */
    public void changePassword(long userId, String newPassword, @Nullable Callback<Void> callback,
                                @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            changePassword(dao(), userId, newPassword);
            return null;
        }, callback, onError));
    }

    static void changePassword(UserDao dao, long userId, String newPassword) {
        char[] passwordChars = newPassword.toCharArray();
        try {
            PasswordHasher.Hash hash = PasswordHasher.hash(passwordChars);
            dao.updatePassword(userId, hash.hash, hash.salt);
        } finally {
            Arrays.fill(passwordChars, '\0');
        }
    }

    public void countUsers(@NonNull Callback<Integer> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().countAll(), callback, onError));
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static User toModel(UserEntity entity) {
        return new User(entity.id, entity.username, entity.displayName,
                User.Role.valueOf(entity.role), entity.active);
    }

    private <T> void run(ThrowingSupplier<T> action, @Nullable Callback<T> callback,
                          @Nullable FailureCallback onError) {
        try {
            T result = action.get();
            if (callback != null) {
                mainHandler.post(() -> callback.onResult(result));
            }
        } catch (Exception e) {
            if (onError != null) {
                mainHandler.post(() -> onError.onError(e));
            }
        }
    }

    private UserDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).userDao();
    }
}
