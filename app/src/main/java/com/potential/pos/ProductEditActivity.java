package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ProductRepository;
import com.potential.pos.data.Session;
import com.potential.pos.databinding.ActivityProductEditBinding;
import com.potential.pos.model.Product;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;

public class ProductEditActivity extends AppCompatActivity {

    public static final String EXTRA_PRODUCT_ID = "product_id";

    private ActivityProductEditBinding b;
    private ProductRepository productRepository;
    private long productId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityProductEditBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndFloatingButton(b.getRoot(), b.toolbar, b.btnSave);

        productRepository = new ProductRepository(this);
        productId = getIntent().getLongExtra(EXTRA_PRODUCT_ID, 0);

        b.toolbar.setNavigationOnClickListener(v -> finish());
        b.toolbar.setTitle(productId == 0
                ? R.string.product_edit_title_new : R.string.product_edit_title_edit);

        if (productId != 0) {
            productRepository.byId(productId, existing -> {
                if (existing != null) {
                    b.inputName.setText(existing.name);
                    b.inputPrice.setText(String.valueOf(existing.price));
                    b.inputBarcode.setText(existing.barcode);
                    b.inputUnit.setText(existing.unitLabel);
                    b.inputReorderLevel.setText(existing.reorderLevelMilli == 0
                            ? "" : String.valueOf(existing.reorderLevelMilli / Qty.ONE));
                    b.switchTracksExpiry.setChecked(existing.tracksExpiry);
                    b.switchArchived.setChecked(existing.archived);

                    if (Session.isOwner()) {
                        b.btnStockHistory.setVisibility(View.VISIBLE);
                        b.btnStockHistory.setOnClickListener(v -> {
                            Intent intent = new Intent(this, StockHistoryActivity.class);
                            intent.putExtra(StockHistoryActivity.EXTRA_PRODUCT_ID, productId);
                            intent.putExtra(StockHistoryActivity.EXTRA_PRODUCT_NAME, existing.name);
                            startActivity(intent);
                        });
                    }
                }
            }, error -> Snackbar.make(b.getRoot(), R.string.product_load_error,
                    Snackbar.LENGTH_LONG).show());
        } else {
            b.switchTracksExpiry.setChecked(true);
        }

        b.btnSave.setOnClickListener(v -> save());
    }

    private void save() {
        String name = text(b.inputName.getText());
        if (name.isEmpty()) {
            b.inputName.setError(getString(R.string.product_name_required));
            b.inputName.requestFocus();
            return;
        }

        long price;
        try {
            price = Kyat.parse(text(b.inputPrice.getText()));
        } catch (IllegalArgumentException e) {
            b.inputPrice.setError(getString(R.string.product_price_invalid));
            b.inputPrice.requestFocus();
            return;
        }
        if (price < 0) {
            b.inputPrice.setError(getString(R.string.product_price_negative));
            b.inputPrice.requestFocus();
            return;
        }

        String reorderLevelText = text(b.inputReorderLevel.getText());
        long reorderLevelMilli;
        try {
            reorderLevelMilli = reorderLevelText.isEmpty() ? 0 : Qty.parse(reorderLevelText);
            if (reorderLevelMilli < 0) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            b.inputReorderLevel.setError(getString(R.string.product_reorder_level_invalid));
            b.inputReorderLevel.requestFocus();
            return;
        }

        String barcode = text(b.inputBarcode.getText());
        b.btnSave.setEnabled(false);

        if (barcode.isEmpty()) {
            doSave(name, price, barcode, reorderLevelMilli);
            return;
        }

        productRepository.byBarcode(barcode, clash -> {
            if (clash != null && clash.id != productId) {
                b.btnSave.setEnabled(true);
                b.inputBarcode.setError(getString(R.string.product_barcode_taken, clash.name));
                b.inputBarcode.requestFocus();
            } else {
                doSave(name, price, barcode, reorderLevelMilli);
            }
        }, error -> {
            b.btnSave.setEnabled(true);
            Snackbar.make(b.getRoot(), R.string.product_save_error, Snackbar.LENGTH_LONG).show();
        });
    }

    private void doSave(String name, long price, String barcode, long reorderLevelMilli) {
        Product product = new Product();
        product.id = productId;
        product.name = name;
        product.price = price;
        product.barcode = barcode;
        product.unitLabel = text(b.inputUnit.getText());
        product.reorderLevelMilli = reorderLevelMilli;
        product.tracksExpiry = b.switchTracksExpiry.isChecked();
        product.archived = b.switchArchived.isChecked();

        productRepository.save(product, saved -> {
            Snackbar.make(b.getRoot(), R.string.product_saved, Snackbar.LENGTH_SHORT).show();
            b.getRoot().postDelayed(this::finish, 400);
        }, error -> {
            b.btnSave.setEnabled(true);
            Snackbar.make(b.getRoot(), R.string.product_save_error, Snackbar.LENGTH_LONG).show();
        });
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }
}
