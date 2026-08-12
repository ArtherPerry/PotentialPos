package com.potential.pos;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ProductRepository;
import com.potential.pos.data.ReceivingDraftRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.StockRepository;
import com.potential.pos.data.entity.GoodsReceiptEntity;
import com.potential.pos.data.entity.ReceivingDraftLineEntity;
import com.potential.pos.data.entity.StockBatchEntity;
import com.potential.pos.databinding.ActivityReceivingBinding;
import com.potential.pos.model.Product;
import com.potential.pos.model.ReceivingLine;
import com.potential.pos.model.User;
import com.potential.pos.money.BusinessDate;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.ProductAdapter;
import com.potential.pos.ui.ReceivingLineAdapter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * One screen, always a basket — see the receiving spec in the design doc.
 * Stock only moves on {@link #post()}; every other mutation here only
 * touches the draft table.
 */
public class ReceivingActivity extends AppCompatActivity {

    private static final String TAG = "ReceivingActivity";

    private ActivityReceivingBinding b;
    private ProductRepository productRepository;
    private ReceivingDraftRepository draftRepository;
    private StockRepository stockRepository;
    private User currentUser;

    private ReceivingLineAdapter basketAdapter;
    private ActivityResultLauncher<Intent> scanLauncher;

    private List<Product> catalogCache = new ArrayList<>();
    private final Map<String, Product> barcodeIndex = new HashMap<>();
    private final Map<Long, Product> productById = new HashMap<>();
    private final List<ReceivingLine> basket = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityReceivingBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndBottomBar(b.getRoot(), b.toolbar, b.postBar);

        currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }
        // Staff never see cost — DESIGN.md §9 — and this screen is all cost.
        if (!currentUser.isOwner()) {
            startActivity(new Intent(this, HubActivity.class));
            finish();
            return;
        }

        productRepository = new ProductRepository(this);
        draftRepository = new ReceivingDraftRepository(this);
        stockRepository = new StockRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        basketAdapter = new ReceivingLineAdapter(this::removeLine);
        b.basketList.setLayoutManager(new LinearLayoutManager(this));
        b.basketList.setAdapter(basketAdapter);

        b.btnAddItem.setOnClickListener(v -> showProductPicker());
        b.btnPost.setOnClickListener(v -> post());

        scanLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    String barcode = result.getData().getStringExtra(ScanActivity.EXTRA_BARCODE);
                    handleScan(barcode);
                });

        boolean freshEntry = savedInstanceState == null;
        loadCatalog(() -> loadDraft(freshEntry));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentUser == null || !currentUser.isOwner()) {
            return;
        }
        loadCatalog(null);
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void loadCatalog(Runnable onLoaded) {
        productRepository.all(products -> {
            catalogCache = products;
            barcodeIndex.clear();
            productById.clear();
            for (Product product : products) {
                productById.put(product.id, product);
                if (product.barcode != null && !product.barcode.isEmpty()) {
                    barcodeIndex.put(product.barcode, product);
                }
            }
            if (onLoaded != null) {
                onLoaded.run();
            }
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    /** Loads the persisted draft. On a fresh (non-rotation) entry with a non-empty draft, offers to resume. */
    private void loadDraft(boolean maybeOfferResume) {
        draftRepository.getAll(draftLines -> {
            basket.clear();
            for (ReceivingDraftLineEntity draftLine : draftLines) {
                Product product = productById.get(draftLine.productId);
                if (product == null) {
                    continue;
                }
                basket.add(new ReceivingLine(draftLine.id, product, draftLine.qtyMilli,
                        draftLine.unitCostMilli / 1000, draftLine.expiryDate));
            }
            renderBasket();
            if (maybeOfferResume && !basket.isEmpty()) {
                showResumeDialog();
            }
        }, error -> {
            Log.w(TAG, "Draft load failed", error);
            Snackbar.make(b.getRoot(), R.string.receiving_load_error, Snackbar.LENGTH_LONG).show();
        });
    }

    private void showResumeDialog() {
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.receiving_resume_message, basket.size()))
                .setPositiveButton(R.string.receiving_resume_action, null)
                .setNegativeButton(R.string.receiving_discard_action, (d, w) -> discardDraft())
                .setCancelable(false)
                .show();
    }

    private void discardDraft() {
        draftRepository.clear(unused -> {
            basket.clear();
            renderBasket();
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    // ---- Add item: pick a product, then quantity/cost/expiry ----

    private void showProductPicker() {
        View sheetView = LayoutInflater.from(this).inflate(R.layout.sheet_pick_product, null);
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(sheetView);

        ProductAdapter pickerAdapter = new ProductAdapter(product -> {
            dialog.dismiss();
            showAddLineDialog(product);
        });
        androidx.recyclerview.widget.RecyclerView pickerList = sheetView.findViewById(R.id.pickerList);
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
            showAddLineDialog(match);
        } else {
            Snackbar.make(b.getRoot(), getString(R.string.sale_barcode_not_found, barcode),
                    Snackbar.LENGTH_LONG).show();
        }
    }

    private void showAddLineDialog(Product product) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_add_receiving_line, null);
        TextView productName = view.findViewById(R.id.lineProductName);
        EditText qtyInput = view.findViewById(R.id.lineQtyInput);
        EditText costInput = view.findViewById(R.id.lineCostInput);
        View expirySection = view.findViewById(R.id.expirySection);
        TextView expiryValue = view.findViewById(R.id.expiryValue);
        View expiryErrorRow = view.findViewById(R.id.expiryErrorRow);
        View btnEditProduct = view.findViewById(R.id.btnEditProduct);

        productName.setText(product.name);
        expirySection.setVisibility(product.tracksExpiry ? View.VISIBLE : View.GONE);

        Integer[] pickedExpiryDate = {null};

        expiryValue.setOnClickListener(v -> {
            LocalDate initial = LocalDate.now();
            new DatePickerDialog(this, (view1, year, month, day) -> {
                LocalDate picked = LocalDate.of(year, month + 1, day);
                pickedExpiryDate[0] = picked.getYear() * 10000 + picked.getMonthValue() * 100
                        + picked.getDayOfMonth();
                expiryValue.setText(picked.format(
                        java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())));
                expiryValue.setTextColor(androidx.core.content.ContextCompat.getColor(this, R.color.ink));
                expiryErrorRow.setVisibility(View.GONE);
            }, initial.getYear(), initial.getMonthValue() - 1, initial.getDayOfMonth()).show();
        });

        btnEditProduct.setOnClickListener(v -> {
            Intent intent = new Intent(this, ProductEditActivity.class);
            intent.putExtra(ProductEditActivity.EXTRA_PRODUCT_ID, product.id);
            startActivity(intent);
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.receiving_add_line_title)
                .setView(view)
                .setPositiveButton(R.string.receiving_add_line_confirm, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirmButton.setOnClickListener(v -> {
                long qtyMilli;
                try {
                    qtyMilli = Qty.parse(text(qtyInput.getText()));
                    if (qtyMilli <= 0) {
                        throw new IllegalArgumentException();
                    }
                } catch (IllegalArgumentException e) {
                    qtyInput.setError(getString(R.string.receiving_qty_invalid));
                    qtyInput.requestFocus();
                    return;
                }

                long costWhole;
                try {
                    costWhole = Kyat.parse(text(costInput.getText()));
                    if (costWhole < 0) {
                        throw new IllegalArgumentException();
                    }
                } catch (IllegalArgumentException e) {
                    costInput.setError(getString(R.string.receiving_cost_invalid));
                    costInput.requestFocus();
                    return;
                }

                Integer expiryDate = pickedExpiryDate[0];
                if (product.tracksExpiry && expiryDate == null) {
                    expiryErrorRow.setVisibility(View.VISIBLE);
                    return;
                }

                dialog.dismiss();
                addLine(product, qtyMilli, costWhole, expiryDate);
            });
        });

        dialog.show();
    }

    private void addLine(Product product, long qtyMilli, long costWhole, Integer expiryDate) {
        long unitCostMilli = costWhole * 1000;
        draftRepository.add(product.id, qtyMilli, unitCostMilli, expiryDate, draftLineId -> {
            basket.add(new ReceivingLine(draftLineId, product, qtyMilli, costWhole, expiryDate));
            renderBasket();
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_add_line_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void removeLine(ReceivingLine line) {
        draftRepository.remove(line.draftLineId, unused -> {
            basket.remove(line);
            renderBasket();
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_remove_line_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void renderBasket() {
        basketAdapter.submit(basket);
        boolean empty = basket.isEmpty();
        b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.basketList.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.btnPost.setEnabled(!empty);

        long total = 0;
        for (ReceivingLine line : basket) {
            total += line.lineCostWhole();
        }
        b.totalAmount.setText(Kyat.formatWithSymbol(total));
    }

    // ---- Posting ----

    private void post() {
        if (basket.isEmpty()) {
            return;
        }

        long now = System.currentTimeMillis();
        int businessDate = BusinessDate.forEpochMillis(now);
        String reference = text(b.inputReference.getText());

        long totalCost = 0;
        List<StockBatchEntity> lines = new ArrayList<>(basket.size());
        for (ReceivingLine line : basket) {
            totalCost += line.lineCostWhole();
            lines.add(new StockBatchEntity(0, UUID.randomUUID().toString(), line.product.id,
                    line.expiryDate, line.qtyMilli, line.qtyMilli, line.unitCostWhole * 1000,
                    now, businessDate, null));
        }

        GoodsReceiptEntity receipt = new GoodsReceiptEntity(0, UUID.randomUUID().toString(),
                reference.isEmpty() ? null : reference, currentUser.id, now, businessDate,
                totalCost, null);

        b.btnPost.setEnabled(false);
        stockRepository.postReceipt(receipt, lines, posted -> {
            // The receipt is committed the moment this callback runs — say so now,
            // unconditionally, rather than tying it to whether the draft cleanup below
            // (a separate, non-critical write) happens to succeed.
            Snackbar.make(b.getRoot(), R.string.receiving_posted_message, Snackbar.LENGTH_LONG).show();
            clearDraftAfterPost(posted.id, true);
        }, error -> {
            b.btnPost.setEnabled(!basket.isEmpty());
            Snackbar.make(b.getRoot(), R.string.receiving_post_error, Snackbar.LENGTH_LONG).show();
        });
    }

    /**
     * Stock is already posted by the time this runs, so a failure here never means the
     * delivery was lost — only that this device's local draft copy is stale. One silent
     * retry covers a transient write hiccup. If it fails twice, the basket is cleared
     * anyway (so this screen can't offer to post the same lines again) and the owner is
     * told plainly not to re-enter the delivery if the lines resurface next time this
     * screen opens — see AUDIT.md item 1 for why that resurfacing is the actual risk here.
     */
    private void clearDraftAfterPost(long receiptId, boolean firstAttempt) {
        draftRepository.clear(unused -> {
            basket.clear();
            b.inputReference.setText("");
            renderBasket();
        }, error -> {
            if (firstAttempt) {
                Log.w(TAG, "Draft clear failed after posting receipt " + receiptId
                        + ", retrying once", error);
                clearDraftAfterPost(receiptId, false);
                return;
            }
            Log.e(TAG, "Draft clear failed twice after posting receipt " + receiptId
                    + " — stale receiving_draft_line rows may resurface next time this screen"
                    + " opens", error);
            basket.clear();
            b.inputReference.setText("");
            renderBasket();
            new AlertDialog.Builder(this)
                    .setTitle(R.string.receiving_draft_clear_failed_title)
                    .setMessage(R.string.receiving_draft_clear_failed_message)
                    .setPositiveButton(R.string.receiving_draft_clear_failed_action, null)
                    .setCancelable(false)
                    .show();
        });
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }
}
