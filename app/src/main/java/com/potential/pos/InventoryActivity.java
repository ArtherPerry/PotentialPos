package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ShopQr;
import com.potential.pos.data.StockRepository;
import com.potential.pos.databinding.ActivityInventoryBinding;
import com.potential.pos.ui.Insets;

public class InventoryActivity extends AppCompatActivity {

    private ActivityInventoryBinding b;
    private StockRepository stockRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityInventoryBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndScrollable(b.getRoot(), b.toolbar, b.menuContainer);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        stockRepository = new StockRepository(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        buildMenu();
    }

    private void buildMenu() {
        b.menuContainer.removeAllViews();

        addRow(getString(R.string.product_list_title),
                getString(R.string.inventory_products_subtitle), null,
                new Intent(this, ProductListActivity.class));

        addRow(getString(R.string.qr_setup_title),
                getString(R.string.inventory_qr_subtitle),
                ShopQr.isConfigured(this) ? ShopQr.label(this)
                        : getString(R.string.inventory_qr_not_set),
                new Intent(this, QrSetupActivity.class));

        addRow(getString(R.string.inventory_receiving_title),
                getString(R.string.inventory_receiving_subtitle), null,
                new Intent(this, ReceivingActivity.class));

        addRow(getString(R.string.inventory_stock_adjustment_title),
                getString(R.string.inventory_stock_adjustment_subtitle), null,
                new Intent(this, StockAdjustmentActivity.class));

        addRow(getString(R.string.inventory_stock_count_title),
                getString(R.string.inventory_stock_count_subtitle), null,
                new Intent(this, StockCountActivity.class));

        addRow(getString(R.string.inventory_users_title),
                getString(R.string.inventory_users_subtitle), null,
                new Intent(this, UserListActivity.class));

        addRow(getString(R.string.inventory_backup_title),
                getString(R.string.inventory_backup_subtitle), null,
                new Intent(this, BackupActivity.class));

        addActionRow(getString(R.string.inventory_recheck_stock_title),
                getString(R.string.inventory_recheck_stock_subtitle), this::recheckStock);

        addComingSoon(getString(R.string.inventory_suppliers_title),
                getString(R.string.inventory_suppliers_subtitle));
    }

    private void recheckStock() {
        stockRepository.recalculateStock(unused -> Snackbar.make(b.getRoot(),
                        R.string.inventory_recheck_stock_success, Snackbar.LENGTH_SHORT).show(),
                error -> Snackbar.make(b.getRoot(), R.string.inventory_recheck_stock_error,
                        Snackbar.LENGTH_LONG).show());
    }

    private void addRow(String title, String subtitle, String badge, Intent destination) {
        View row = LayoutInflater.from(this)
                .inflate(R.layout.item_menu_row, b.menuContainer, false);
        ((TextView) row.findViewById(R.id.menuTitle)).setText(title);
        ((TextView) row.findViewById(R.id.menuSubtitle)).setText(subtitle);

        TextView badgeView = row.findViewById(R.id.menuBadge);
        if (badge != null) {
            badgeView.setText(badge);
            badgeView.setVisibility(View.VISIBLE);
        }

        row.setOnClickListener(v -> startActivity(destination));
        b.menuContainer.addView(row);
    }

    /** Same row shape as {@link #addRow}, but triggers an action instead of navigating. */
    private void addActionRow(String title, String subtitle, Runnable action) {
        View row = LayoutInflater.from(this)
                .inflate(R.layout.item_menu_row, b.menuContainer, false);
        ((TextView) row.findViewById(R.id.menuTitle)).setText(title);
        ((TextView) row.findViewById(R.id.menuSubtitle)).setText(subtitle);

        row.setOnClickListener(v -> action.run());
        b.menuContainer.addView(row);
    }

    /**
     * Shown but disabled. Hiding unbuilt features would leave the owner
     * unsure whether the app can do them at all.
     */
    private void addComingSoon(String title, String subtitle) {
        View row = LayoutInflater.from(this)
                .inflate(R.layout.item_menu_row, b.menuContainer, false);
        ((TextView) row.findViewById(R.id.menuTitle)).setText(title);
        ((TextView) row.findViewById(R.id.menuSubtitle)).setText(subtitle);

        TextView badgeView = row.findViewById(R.id.menuBadge);
        badgeView.setText(R.string.inventory_coming_soon_badge);
        badgeView.setVisibility(View.VISIBLE);

        row.setAlpha(0.45f);
        row.setClickable(false);
        b.menuContainer.addView(row);
    }
}