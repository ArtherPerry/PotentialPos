package com.potential.pos;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.CatalogStore;
import com.potential.pos.databinding.ActivityProductEditBinding;
import com.potential.pos.model.Product;
import com.potential.pos.money.Kyat;

public class ProductEditActivity extends AppCompatActivity {

    public static final String EXTRA_PRODUCT_ID = "product_id";

    private ActivityProductEditBinding b;
    private long productId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityProductEditBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        productId = getIntent().getLongExtra(EXTRA_PRODUCT_ID, 0);

        b.toolbar.setNavigationOnClickListener(v -> finish());
        b.toolbar.setTitle(productId == 0 ? "New product" : "Edit product");

        if (productId != 0) {
            Product existing = CatalogStore.byId(productId);
            if (existing != null) {
                b.inputName.setText(existing.name);
                b.inputPrice.setText(String.valueOf(existing.price));
                b.inputBarcode.setText(existing.barcode);
                b.inputUnit.setText(existing.unitLabel);
                b.switchArchived.setChecked(existing.archived);
            }
        }

        b.btnSave.setOnClickListener(v -> save());
    }

    private void save() {
        String name = text(b.inputName.getText());
        if (name.isEmpty()) {
            b.inputName.setError("Name is required");
            b.inputName.requestFocus();
            return;
        }

        long price;
        try {
            price = Kyat.parse(text(b.inputPrice.getText()));
        } catch (IllegalArgumentException e) {
            b.inputPrice.setError("Enter a whole kyat amount");
            b.inputPrice.requestFocus();
            return;
        }
        if (price < 0) {
            b.inputPrice.setError("Price cannot be negative");
            b.inputPrice.requestFocus();
            return;
        }

        String barcode = text(b.inputBarcode.getText());
        if (!barcode.isEmpty()) {
            Product clash = CatalogStore.byBarcode(barcode);
            if (clash != null && clash.id != productId) {
                b.inputBarcode.setError("Already used by " + clash.name);
                b.inputBarcode.requestFocus();
                return;
            }
        }

        Product product = new Product();
        product.id = productId;
        product.name = name;
        product.price = price;
        product.barcode = barcode;
        product.unitLabel = text(b.inputUnit.getText());
        product.archived = b.switchArchived.isChecked();

        CatalogStore.save(product);
        Snackbar.make(b.getRoot(), "Saved", Snackbar.LENGTH_SHORT).show();
        b.getRoot().postDelayed(this::finish, 400);
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }
}