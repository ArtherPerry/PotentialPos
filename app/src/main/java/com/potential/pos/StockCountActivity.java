package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ProductRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.StockRepository;
import com.potential.pos.data.entity.StockCountEntity;
import com.potential.pos.data.entity.StockCountLineEntity;
import com.potential.pos.databinding.ActivityStockCountBinding;
import com.potential.pos.model.Product;
import com.potential.pos.model.User;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.StockCountLineAdapter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OWNER ONLY. Start, count, review variances, post — see DESIGN.md §3.4 and
 * StockDao#postCount.
 *
 * <p>{@code system_qty_milli} is snapshotted once, the moment the count
 * starts ({@link StockRepository#startCount}) — never re-derived here.
 * Nothing this screen does touches {@code stock_movement} or {@code
 * product.stock_qty_milli} until {@link #post()} actually posts; entering a
 * counted quantity only ever writes to {@code stock_count_line}, the same
 * way the receiving draft only ever touches its own table before posting.
 */
public class StockCountActivity extends AppCompatActivity {

    private ActivityStockCountBinding b;
    private ProductRepository productRepository;
    private StockRepository stockRepository;
    private User currentUser;

    private final Map<Long, Product> productById = new HashMap<>();
    private StockCountEntity currentCount;
    private final List<StockCountLineEntity> lines = new ArrayList<>();
    private StockCountLineAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityStockCountBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndFloatingButton(b.getRoot(), b.toolbar, b.btnPost);
        Insets.applyBottomInset(b.emptyState);

        currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }
        if (!currentUser.isOwner()) {
            startActivity(new Intent(this, HubActivity.class));
            finish();
            return;
        }

        productRepository = new ProductRepository(this);
        stockRepository = new StockRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        adapter = new StockCountLineAdapter(this::showCountEntryDialog);
        b.countList.setLayoutManager(new LinearLayoutManager(this));
        b.countList.setAdapter(adapter);

        b.btnStartCount.setOnClickListener(v -> startCount());
        b.btnAbandon.setOnClickListener(v -> confirmAbandon());
        b.btnPost.setOnClickListener(v -> confirmPost());

        loadCatalogThenCount();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentUser == null || !currentUser.isOwner()) {
            return;
        }
        loadCatalogThenCount();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void loadCatalogThenCount() {
        productRepository.all(products -> {
            productById.clear();
            for (Product product : products) {
                productById.put(product.id, product);
            }
            loadCurrentCount();
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    /** An open count survives leaving the screen and closing the app — resume it here if one exists. */
    private void loadCurrentCount() {
        stockRepository.currentOpenCount(count -> {
            currentCount = count;
            if (count == null) {
                showEmptyState();
            } else {
                loadLines();
            }
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void loadLines() {
        stockRepository.linesForCount(currentCount.id, loadedLines -> {
            lines.clear();
            lines.addAll(loadedLines);
            showCountingState();
        }, error -> Snackbar.make(b.getRoot(), R.string.receiving_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void showEmptyState() {
        b.emptyState.setVisibility(View.VISIBLE);
        b.countingState.setVisibility(View.GONE);
    }

    private void showCountingState() {
        b.emptyState.setVisibility(View.GONE);
        b.countingState.setVisibility(View.VISIBLE);
        renderLines();
    }

    private void renderLines() {
        List<StockCountLineAdapter.Row> rows = new ArrayList<>();
        int counted = 0;
        for (StockCountLineEntity line : lines) {
            Product product = productById.get(line.productId);
            if (product == null) {
                continue;
            }
            rows.add(new StockCountLineAdapter.Row(line, product));
            if (line.countedQtyMilli != null) {
                counted++;
            }
        }
        adapter.submit(rows);
        b.countProgress.setText(getString(R.string.stock_count_progress, counted, rows.size()));
    }

    /** Snapshots every active product's current quantity right now — see the class note. */
    private void startCount() {
        b.btnStartCount.setEnabled(false);
        stockRepository.startCount(currentUser.id, count -> {
            b.btnStartCount.setEnabled(true);
            currentCount = count;
            loadLines();
        }, error -> {
            b.btnStartCount.setEnabled(true);
            Snackbar.make(b.getRoot(), R.string.stock_count_start_error, Snackbar.LENGTH_LONG).show();
        });
    }

    private void showCountEntryDialog(StockCountLineAdapter.Row row) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (row.line.countedQtyMilli != null) {
            input.setText(Qty.format(row.line.countedQtyMilli));
        }
        input.setHint(R.string.tender_amount_hint);

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input);

        new AlertDialog.Builder(this)
                .setTitle(row.product.name)
                .setView(wrapper)
                .setPositiveButton(R.string.stock_count_entry_save, (d, w) -> {
                    long qty;
                    try {
                        qty = Qty.parse(input.getText().toString());
                        if (qty < 0) {
                            throw new IllegalArgumentException();
                        }
                    } catch (IllegalArgumentException e) {
                        Snackbar.make(b.getRoot(), R.string.stock_count_qty_invalid,
                                Snackbar.LENGTH_LONG).show();
                        return;
                    }
                    saveCountedQty(row.line.id, qty);
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Only ever writes to stock_count_line — never stock_movement, never the product cache. */
    private void saveCountedQty(long lineId, long countedQtyMilli) {
        stockRepository.recordCount(lineId, countedQtyMilli, unused -> {
            for (StockCountLineEntity line : lines) {
                if (line.id == lineId) {
                    line.countedQtyMilli = countedQtyMilli;
                    line.varianceMilli = countedQtyMilli - line.systemQtyMilli;
                    break;
                }
            }
            renderLines();
        }, error -> Snackbar.make(b.getRoot(), R.string.stock_count_save_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void confirmAbandon() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.stock_count_abandon_title)
                .setMessage(R.string.stock_count_abandon_message)
                .setPositiveButton(R.string.stock_count_abandon_confirm, (d, w) -> abandonCount())
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void abandonCount() {
        stockRepository.abandonCount(currentCount.id, unused -> {
            currentCount = null;
            lines.clear();
            showEmptyState();
        }, error -> Snackbar.make(b.getRoot(), R.string.stock_count_save_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void confirmPost() {
        int varianceCount = 0;
        for (StockCountLineEntity line : lines) {
            if (line.countedQtyMilli != null && line.varianceMilli != null && line.varianceMilli != 0) {
                varianceCount++;
            }
        }
        String message = varianceCount == 0
                ? getString(R.string.stock_count_post_no_variance_message)
                : getString(R.string.stock_count_post_variance_message, varianceCount);

        new AlertDialog.Builder(this)
                .setTitle(R.string.stock_count_post_title)
                .setMessage(message)
                .setPositiveButton(R.string.stock_count_post_confirm, (d, w) -> post())
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void post() {
        b.btnPost.setEnabled(false);
        stockRepository.postCount(currentCount.id, currentUser.id, posted -> {
            Snackbar.make(b.getRoot(), R.string.stock_count_posted, Snackbar.LENGTH_LONG).show();
            currentCount = null;
            lines.clear();
            showEmptyState();
        }, error -> {
            b.btnPost.setEnabled(true);
            Snackbar.make(b.getRoot(), R.string.stock_count_post_error, Snackbar.LENGTH_LONG).show();
        });
    }
}
