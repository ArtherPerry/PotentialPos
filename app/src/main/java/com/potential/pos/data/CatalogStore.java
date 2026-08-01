package com.potential.pos.data;

import com.potential.pos.model.Product;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * In-memory product store for prototyping. Replaced by a Room DAO in Phase 1.
 *
 * <p>Static state is deliberate and temporary — it survives activity changes
 * without any wiring. Do not carry this pattern into the real data layer.
 */
public final class CatalogStore {

    private static final List<Product> PRODUCTS = new ArrayList<>();
    private static long nextId = 1;

    static {
        seed();
    }

    private CatalogStore() {
    }

    private static void seed() {
        add("ခေါက်ဆွဲခြောက်", 500);
        add("ရေသန့်ဘူး", 500);
        add("ကြက်ဥ", 400);
        add("ဆပ်ပြာ", 1500);
        add("သွားတိုက်ဆေး", 3000);
        add("စားဆီ ၁ လီတာ", 6500);
        add("သကြား ၁ ကီလို", 3000);
        add("ဆန် ၁ ပြည်", 3500);
        add("နို့ဆီ", 1800);
        add("မီးခြစ်", 200);
        add("ဆား", 700);
        add("ကော်ဖီမစ်", 350);
    }

    private static void add(String name, long price) {
        Product p = new Product(nextId++, name, price);
        PRODUCTS.add(p);
    }

    /** Products available for selling. */
    public static List<Product> active() {
        List<Product> result = new ArrayList<>();
        for (Product p : PRODUCTS) {
            if (!p.archived) {
                result.add(p);
            }
        }
        return result;
    }

    /** Every product, including archived ones. */
    public static List<Product> all() {
        return new ArrayList<>(PRODUCTS);
    }

    public static Product byId(long id) {
        for (Product p : PRODUCTS) {
            if (p.id == id) {
                return p;
            }
        }
        return null;
    }

    /** Returns the product with this barcode, or null. Empty barcodes never match. */
    public static Product byBarcode(String barcode) {
        if (barcode == null || barcode.trim().isEmpty()) {
            return null;
        }
        String target = barcode.trim();
        for (Product p : PRODUCTS) {
            if (target.equals(p.barcode)) {
                return p;
            }
        }
        return null;
    }

    /** Inserts when {@code id} is 0, otherwise updates in place. */
    public static long save(Product edited) {
        if (edited.id == 0) {
            edited.id = nextId++;
            PRODUCTS.add(edited);
            return edited.id;
        }
        Product existing = byId(edited.id);
        if (existing != null) {
            existing.name = edited.name;
            existing.price = edited.price;
            existing.barcode = edited.barcode;
            existing.unitLabel = edited.unitLabel;
            existing.archived = edited.archived;
        }
        return edited.id;
    }

    /** Case-insensitive substring search over name and barcode. */
    public static List<Product> search(String query, boolean includeArchived) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Product> source = includeArchived ? all() : active();
        if (q.isEmpty()) {
            return source;
        }
        List<Product> matches = new ArrayList<>();
        for (Product p : source) {
            boolean nameHit = p.name.toLowerCase(Locale.ROOT).contains(q);
            boolean codeHit = p.barcode != null
                    && p.barcode.toLowerCase(Locale.ROOT).contains(q);
            if (nameHit || codeHit) {
                matches.add(p);
            }
        }
        return matches;
    }
}