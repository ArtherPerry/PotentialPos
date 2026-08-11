package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.potential.pos.data.Session;
import com.potential.pos.databinding.ActivityReportsBinding;
import com.potential.pos.model.User;

/**
 * OWNER ONLY — every report here can reveal cost or margin, which staff
 * must never see. Matches InventoryActivity's menu pattern.
 */
public class ReportsActivity extends AppCompatActivity {

    private ActivityReportsBinding b;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityReportsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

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

        b.toolbar.setNavigationOnClickListener(v -> finish());
        buildMenu();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void buildMenu() {
        b.menuContainer.removeAllViews();

        addRow(getString(R.string.reports_expiry_title),
                getString(R.string.reports_expiry_subtitle),
                new Intent(this, ExpiryReportActivity.class));

        addRow(getString(R.string.reports_low_stock_title),
                getString(R.string.reports_low_stock_subtitle),
                new Intent(this, LowStockReportActivity.class));

        addRow(getString(R.string.reports_valuation_title),
                getString(R.string.reports_valuation_subtitle),
                new Intent(this, StockValuationReportActivity.class));

        addRow(getString(R.string.reports_sales_ranking_title),
                getString(R.string.reports_sales_ranking_subtitle),
                new Intent(this, SalesRankingReportActivity.class));

        addComingSoon(getString(R.string.reports_daily_summary_title),
                getString(R.string.reports_daily_summary_subtitle));
    }

    private void addRow(String title, String subtitle, Intent destination) {
        View row = LayoutInflater.from(this)
                .inflate(R.layout.item_menu_row, b.menuContainer, false);
        ((TextView) row.findViewById(R.id.menuTitle)).setText(title);
        ((TextView) row.findViewById(R.id.menuSubtitle)).setText(subtitle);

        row.setOnClickListener(v -> startActivity(destination));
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
