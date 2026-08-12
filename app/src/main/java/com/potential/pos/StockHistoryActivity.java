package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.Session;
import com.potential.pos.data.StockRepository;
import com.potential.pos.data.dao.StockMovementHistoryRow;
import com.potential.pos.databinding.ActivityStockHistoryBinding;
import com.potential.pos.model.User;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.StockHistoryAdapter;

import java.util.List;

/**
 * A product's stock movements, newest first — what makes the ledger useful
 * rather than just correct. Owner only, reached from ProductEditActivity.
 */
public class StockHistoryActivity extends AppCompatActivity {

    public static final String EXTRA_PRODUCT_ID = "product_id";
    public static final String EXTRA_PRODUCT_NAME = "product_name";

    private ActivityStockHistoryBinding b;
    private StockRepository stockRepository;
    private long productId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityStockHistoryBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndScrollable(b.getRoot(), b.toolbar, b.historyList);

        User currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }
        if (!currentUser.isOwner()) {
            startActivity(new Intent(this, HubActivity.class));
            finish();
            return;
        }

        productId = getIntent().getLongExtra(EXTRA_PRODUCT_ID, 0);
        if (productId == 0) {
            finish();
            return;
        }
        String productName = getIntent().getStringExtra(EXTRA_PRODUCT_NAME);

        stockRepository = new StockRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());
        if (productName != null && !productName.isEmpty()) {
            b.toolbar.setSubtitle(productName);
        }

        StockHistoryAdapter adapter = new StockHistoryAdapter();
        b.historyList.setLayoutManager(new LinearLayoutManager(this));
        b.historyList.setAdapter(adapter);

        stockRepository.historyForProduct(productId, (List<StockMovementHistoryRow> rows) -> {
            adapter.submit(rows);
            boolean empty = rows.isEmpty();
            b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
            b.historyList.setVisibility(empty ? View.GONE : View.VISIBLE);
        }, error -> Snackbar.make(b.getRoot(), R.string.stock_history_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
