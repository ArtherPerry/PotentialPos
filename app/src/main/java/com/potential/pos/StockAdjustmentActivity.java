package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ProductRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.StockRepository;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.databinding.ActivityStockAdjustmentBinding;
import com.potential.pos.model.Product;
import com.potential.pos.model.User;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.ProductAdapter;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * OWNER ONLY — writing off stock is how theft gets hidden. A single
 * correction at a time: pick a product, a required reason, a quantity, and
 * (for a tracks_expiry product) which batch. See DESIGN.md §3.4 and
 * StockDao#postAdjustment for why the reason is stored as the movement
 * type, not buried in the note.
 */
public class StockAdjustmentActivity extends AppCompatActivity {

    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault());

    private ActivityStockAdjustmentBinding b;
    private ProductRepository productRepository;
    private StockRepository stockRepository;
    private User currentUser;

    private List<Product> catalogCache = new ArrayList<>();
    private final Map<String, Product> barcodeIndex = new HashMap<>();
    private ActivityResultLauncher<Intent> scanLauncher;

    private Product selectedProduct;
    private List<StockBatchEntity> selectedProductBatches = new ArrayList<>();
    private Long selectedBatchId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityStockAdjustmentBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndScrollable(b.getRoot(), b.toolbar, b.formContent);

        currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }
        // Writing off stock is how theft gets hidden — owner only.
        if (!currentUser.isOwner()) {
            startActivity(new Intent(this, HubActivity.class));
            finish();
            return;
        }

        productRepository = new ProductRepository(this);
        stockRepository = new StockRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());
        b.productSelector.setOnClickListener(v -> showProductPicker());
        b.batchSelector.setOnClickListener(v -> showBatchPicker());
        b.btnSave.setOnClickListener(v -> attemptSave());

        scanLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    String barcode = result.getData().getStringExtra(ScanActivity.EXTRA_BARCODE);
                    handleScan(barcode);
                });

        loadCatalog();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentUser == null || !currentUser.isOwner()) {
            return;
        }
        loadCatalog();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void loadCatalog() {
        productRepository.all(products -> {
            catalogCache = products;
            barcodeIndex.clear();
            for (Product product : products) {
                if (product.barcode != null && !product.barcode.isEmpty()) {
                    barcodeIndex.put(product.barcode, product);
                }
            }
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    // ---- Product picker — same search/scan sheet as receiving ----

    private void showProductPicker() {
        View sheetView = LayoutInflater.from(this).inflate(R.layout.sheet_pick_product, null);
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(sheetView);

        ProductAdapter pickerAdapter = new ProductAdapter(product -> {
            dialog.dismiss();
            selectProduct(product);
        });
        RecyclerView pickerList = sheetView.findViewById(R.id.pickerList);
        pickerList.setLayoutManager(new LinearLayoutManager(this));
        pickerList.setAdapter(pickerAdapter);
        pickerAdapter.submit(catalogCache);

        EditText searchBox = sheetView.findViewById(R.id.pickerSearchBox);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int c, int d) {
                pickerAdapter.submit(filterCatalog(s.toString()));
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        sheetView.findViewById(R.id.btnPickerScan).setOnClickListener(v -> {
            dialog.dismiss();
            scanLauncher.launch(new Intent(this, ScanActivity.class));
        });

        dialog.show();
    }

    private List<Product> filterCatalog(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return catalogCache;
        }
        List<Product> matches = new ArrayList<>();
        for (Product p : catalogCache) {
            boolean nameHit = p.name.toLowerCase(Locale.ROOT).contains(q);
            boolean codeHit = p.barcode != null && p.barcode.toLowerCase(Locale.ROOT).contains(q);
            if (nameHit || codeHit) {
                matches.add(p);
            }
        }
        return matches;
    }

    private void handleScan(String barcode) {
        if (barcode == null || barcode.trim().isEmpty()) {
            return;
        }
        Product match = barcodeIndex.get(barcode.trim());
        if (match != null) {
            selectProduct(match);
        } else {
            Snackbar.make(b.getRoot(), getString(R.string.sale_barcode_not_found, barcode),
                    Snackbar.LENGTH_LONG).show();
        }
    }

    private void selectProduct(Product product) {
        selectedProduct = product;
        selectedBatchId = null;
        selectedProductBatches = new ArrayList<>();

        b.productSelector.setText(product.name);
        b.productSelector.setTextColor(ContextCompat.getColor(this, R.color.ink));
        b.productStockInfo.setVisibility(View.VISIBLE);
        b.productStockInfo.setText(getString(R.string.stock_adjustment_current_stock,
                Qty.format(product.stockQtyMilli)));
        b.batchSection.setVisibility(View.GONE);

        if (!product.tracksExpiry) {
            return;
        }
        stockRepository.batchesForProduct(product.id, batches -> {
            // Only meaningful if this is still the selected product — the
            // owner may have picked a different one before this returned.
            if (selectedProduct != product) {
                return;
            }
            selectedProductBatches = sortedByExpiry(batches);
            if (selectedProductBatches.isEmpty()) {
                b.batchSection.setVisibility(View.GONE);
                return;
            }
            // Default to soonest-expiring.
            selectedBatchId = selectedProductBatches.get(0).id;
            b.batchSection.setVisibility(View.VISIBLE);
            updateBatchSelectorText();
        }, error -> b.batchSection.setVisibility(View.GONE));
    }

    private static List<StockBatchEntity> sortedByExpiry(List<StockBatchEntity> batches) {
        List<StockBatchEntity> sorted = new ArrayList<>(batches);
        sorted.sort(Comparator
                .comparing((StockBatchEntity batch) ->
                        batch.expiryDate == null ? Integer.MAX_VALUE : batch.expiryDate)
                .thenComparingLong(batch -> batch.id));
        return sorted;
    }

    // ---- Batch picker (tracks_expiry products only) ----

    private void showBatchPicker() {
        if (selectedProductBatches.isEmpty()) {
            return;
        }
        CharSequence[] items = new CharSequence[selectedProductBatches.size()];
        int checkedIndex = 0;
        for (int i = 0; i < selectedProductBatches.size(); i++) {
            StockBatchEntity batch = selectedProductBatches.get(i);
            items[i] = formatBatchRow(batch);
            if (selectedBatchId != null && batch.id == selectedBatchId) {
                checkedIndex = i;
            }
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.stock_adjustment_pick_batch_title)
                .setSingleChoiceItems(items, checkedIndex, (dialog, which) -> {
                    selectedBatchId = selectedProductBatches.get(which).id;
                    updateBatchSelectorText();
                    dialog.dismiss();
                })
                .show();
    }

    private void updateBatchSelectorText() {
        for (StockBatchEntity batch : selectedProductBatches) {
            if (batch.id == selectedBatchId) {
                b.batchSelector.setText(formatBatchRow(batch));
                return;
            }
        }
    }

    private String formatBatchRow(StockBatchEntity batch) {
        String expiry = batch.expiryDate != null
                ? formatExpiry(batch.expiryDate) : getString(R.string.receiving_expiry_not_set);
        return getString(R.string.stock_adjustment_batch_row, expiry,
                Qty.format(batch.qtyRemainingMilli));
    }

    private static String formatExpiry(int yyyymmdd) {
        int year = yyyymmdd / 10000;
        int month = (yyyymmdd / 100) % 100;
        int day = yyyymmdd % 100;
        return LocalDate.of(year, month, day).format(EXPIRY_FORMAT);
    }

    // ---- Save ----

    private void attemptSave() {
        if (selectedProduct == null) {
            Snackbar.make(b.getRoot(), R.string.stock_adjustment_product_required,
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        String reasonType = selectedReasonType();
        if (reasonType == null) {
            Snackbar.make(b.getRoot(), R.string.stock_adjustment_reason_required,
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        long qtyMilli;
        try {
            qtyMilli = Qty.parse(text(b.inputQty.getText()));
            if (qtyMilli <= 0) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            b.inputQty.setError(getString(R.string.stock_adjustment_qty_invalid));
            b.inputQty.requestFocus();
            return;
        }

        boolean isIncrease = StockMovementEntity.TYPE_FOUND.equals(reasonType);
        long qtyMilliSigned = isIncrease ? qtyMilli : -qtyMilli;
        Long batchId = (selectedProduct.tracksExpiry && !selectedProductBatches.isEmpty())
                ? selectedBatchId : null;
        String note = text(b.inputNote.getText());

        b.btnSave.setEnabled(false);
        stockRepository.postAdjustment(selectedProduct.id, batchId, qtyMilliSigned, reasonType,
                note.isEmpty() ? null : note, currentUser.id, unused -> {
                    Snackbar.make(b.getRoot(), R.string.stock_adjustment_saved,
                            Snackbar.LENGTH_SHORT).show();
                    resetForm();
                }, error -> {
                    b.btnSave.setEnabled(true);
                    Snackbar.make(b.getRoot(), R.string.stock_adjustment_save_error,
                            Snackbar.LENGTH_LONG).show();
                });
    }

    private String selectedReasonType() {
        int checkedId = b.reasonGroup.getCheckedRadioButtonId();
        if (checkedId == R.id.reasonExpired) {
            return StockMovementEntity.TYPE_EXPIRED;
        } else if (checkedId == R.id.reasonDamaged) {
            return StockMovementEntity.TYPE_DAMAGED;
        } else if (checkedId == R.id.reasonStaffUse) {
            return StockMovementEntity.TYPE_STAFF_USE;
        } else if (checkedId == R.id.reasonMissing) {
            return StockMovementEntity.TYPE_MISSING;
        } else if (checkedId == R.id.reasonFound) {
            return StockMovementEntity.TYPE_FOUND;
        }
        return null;
    }

    private void resetForm() {
        b.btnSave.setEnabled(true);
        b.reasonGroup.clearCheck();
        b.inputQty.setText("");
        b.inputNote.setText("");
        selectedProduct = null;
        selectedBatchId = null;
        selectedProductBatches = new ArrayList<>();
        b.productSelector.setText(R.string.stock_adjustment_product_placeholder);
        b.productSelector.setTextColor(ContextCompat.getColor(this, R.color.ink_faint));
        b.productStockInfo.setVisibility(View.GONE);
        b.batchSection.setVisibility(View.GONE);
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }
}
