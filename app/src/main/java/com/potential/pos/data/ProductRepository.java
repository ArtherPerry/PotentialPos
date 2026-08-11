package com.potential.pos.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.potential.pos.data.dao.ProductDao;
import com.potential.pos.data.entity.ProductEntity;
import com.potential.pos.model.Product;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * See SettingRepository for the threading pattern this follows. Callers get
 * back {@link Product}, the app-wide model, not the Room entity — screens
 * never see {@link ProductEntity} directly.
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

    /** Sellable products only — what the sale screen's catalog cache loads. */
    public void active(@NonNull Callback<List<Product>> callback,
                        @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> toModels(dao().active()), callback, onError));
    }

    public void all(@NonNull Callback<List<Product>> callback,
                     @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> toModels(dao().all()), callback, onError));
    }

    public void byId(long id, @NonNull Callback<Product> callback,
                      @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> toModel(dao().byId(id)), callback, onError));
    }

    public void byBarcode(String barcode, @NonNull Callback<Product> callback,
                           @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> toModel(dao().byBarcode(barcode)), callback, onError));
    }

    public void search(String query, boolean includeArchived,
                        @NonNull Callback<List<Product>> callback,
                        @Nullable FailureCallback onError) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        executor.execute(() ->
                run(() -> toModels(dao().search(normalized, includeArchived)), callback, onError));
    }

    /**
     * Inserts if {@code product.id == 0}, otherwise updates. Derives
     * {@code search_key} from name and barcode, and — for new products only
     * — {@code sort_order} as the current max plus one.
     */
    public void save(Product product, @Nullable Callback<Product> callback,
                      @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            ProductDao dao = dao();
            long now = System.currentTimeMillis();
            String searchKey = buildSearchKey(product.name, product.barcode);
            String barcode = (product.barcode == null || product.barcode.isEmpty())
                    ? null : product.barcode;
            String unitLabel = product.unitLabel == null ? "" : product.unitLabel;

            if (product.id == 0) {
                int nextSortOrder = dao.maxSortOrder() + 1;
                ProductEntity entity = new ProductEntity(0, UUID.randomUUID().toString(),
                        product.name, searchKey, nextSortOrder, barcode, unitLabel,
                        product.price, product.tracksExpiry, product.reorderLevelMilli, 0L, 0L,
                        product.archived, now, now);
                entity.id = dao.insert(entity);
                return toModel(entity);
            }

            ProductEntity existing = dao.byId(product.id);
            if (existing == null) {
                throw new IllegalStateException("Product not found: " + product.id);
            }
            existing.name = product.name;
            existing.searchKey = searchKey;
            existing.barcode = barcode;
            existing.unitLabel = unitLabel;
            existing.price = product.price;
            existing.tracksExpiry = product.tracksExpiry;
            existing.reorderLevelMilli = product.reorderLevelMilli;
            existing.archived = product.archived;
            existing.updatedAt = now;
            // stockQtyMilli / avgCostMilli are never touched here — the stock
            // subsystem owns them exclusively, inside a posted transaction.
            dao.update(existing);
            return toModel(existing);
        }, callback, onError));
    }

    public void archive(long id, @Nullable Callback<Void> callback,
                         @Nullable FailureCallback onError) {
        executor.execute(() -> run(() -> {
            dao().archive(id, System.currentTimeMillis());
            return null;
        }, callback, onError));
    }

    private static List<Product> toModels(List<ProductEntity> entities) {
        List<Product> result = new ArrayList<>(entities.size());
        for (ProductEntity entity : entities) {
            result.add(toModel(entity));
        }
        return result;
    }

    @Nullable
    private static Product toModel(@Nullable ProductEntity entity) {
        if (entity == null) {
            return null;
        }
        Product product = new Product();
        product.id = entity.id;
        product.name = entity.name;
        product.price = entity.price;
        product.barcode = entity.barcode == null ? "" : entity.barcode;
        product.unitLabel = entity.unitLabel == null ? "" : entity.unitLabel;
        product.archived = entity.archived;
        product.tracksExpiry = entity.tracksExpiry;
        product.reorderLevelMilli = entity.reorderLevelMilli;
        product.stockQtyMilli = entity.stockQtyMilli;
        product.avgCostMilli = entity.avgCostMilli;
        return product;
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
