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
        executor.execute(() -> run(() -> {
            if (username == null || password == null) {
                return null;
            }
            UserEntity entity = dao().findByUsername(normalizeUsername(username));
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
        }, callback, onError));
    }

    public void create(String username, String displayName, User.Role role, String password,
                        @NonNull Callback<User> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            String normalized = normalizeUsername(username);
            if (dao().findByUsername(normalized) != null) {
                throw new IllegalStateException("Username already exists");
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
            long id = dao().insert(entity);
            entity.id = id;
            return toModel(entity);
        }, callback, onError));
    }

    public void list(@NonNull Callback<List<User>> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            List<UserEntity> entities = dao().getAll();
            List<User> users = new ArrayList<>(entities.size());
            for (UserEntity entity : entities) {
                users.add(toModel(entity));
            }
            return users;
        }, callback, onError));
    }

    public void setActive(long userId, boolean active, @Nullable Callback<Void> callback,
                           @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().setActive(userId, active);
            return null;
        }, callback, onError));
    }

    /** Rejects passwords under {@link PasswordHasher#MIN_PASSWORD_LENGTH} characters. */
    public void changePassword(long userId, String newPassword, @Nullable Callback<Void> callback,
                                @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            char[] passwordChars = newPassword.toCharArray();
            try {
                PasswordHasher.Hash hash = PasswordHasher.hash(passwordChars);
                dao().updatePassword(userId, hash.hash, hash.salt);
            } finally {
                Arrays.fill(passwordChars, '\0');
            }
            return null;
        }, callback, onError));
    }

    public void countUsers(@NonNull Callback<Integer> callback, @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().countAll(), callback, onError));
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private static User toModel(UserEntity entity) {
        return new User(entity.id, entity.username, entity.displayName,
                User.Role.valueOf(entity.role));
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
