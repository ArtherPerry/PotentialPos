package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.ProductDao;
import com.potential.pos.data.entity.ProductEntity;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Not wired into any screen yet — CatalogStore remains the sale/inventory
 * screens' data source until D3. See SettingRepository for the threading
 * pattern this follows.
 */
public final class ProductRepository {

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

    public ProductRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void active(@NonNull Callback<List<ProductEntity>> callback,
                        @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().active(), callback, onError));
    }

    public void all(@NonNull Callback<List<ProductEntity>> callback,
                     @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().all(), callback, onError));
    }

    public void byId(long id, @NonNull Callback<ProductEntity> callback,
                      @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().byId(id), callback, onError));
    }

    public void byBarcode(String barcode, @NonNull Callback<ProductEntity> callback,
                           @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> dao().byBarcode(barcode), callback, onError));
    }

    public void search(String query, @NonNull Callback<List<ProductEntity>> callback,
                        @Nullable FailureCallback onError) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        executor.execute(() -> run(() -> dao().search(normalized), callback, onError));
    }

    /** Inserts if {@code product.id == 0}, otherwise updates. Derives search_key. */
    public void save(ProductEntity product, @Nullable Callback<ProductEntity> callback,
                      @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            long now = System.currentTimeMillis();
            product.searchKey = buildSearchKey(product.name, product.barcode);
            product.updatedAt = now;
            if (product.id == 0) {
                if (product.uid == null) {
                    product.uid = UUID.randomUUID().toString();
                }
                product.createdAt = now;
                product.id = dao().insert(product);
            } else {
                dao().update(product);
            }
            return product;
        }, callback, onError));
    }

    public void archive(long id, @Nullable Callback<Void> callback,
                         @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().archive(id, System.currentTimeMillis());
            return null;
        }, callback, onError));
    }

    private static String buildSearchKey(String name, @Nullable String barcode) {
        StringBuilder key = new StringBuilder();
        if (name != null) {
            key.append(name.trim().toLowerCase(Locale.ROOT));
        }
        if (barcode != null && !barcode.isEmpty()) {
            key.append(' ').append(barcode.trim().toLowerCase(Locale.ROOT));
        }
        return key.toString();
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

    private ProductDao dao() throws DatabaseKeyException {
        return PotentialDatabase.getInstance(appContext).productDao();
    }
}
