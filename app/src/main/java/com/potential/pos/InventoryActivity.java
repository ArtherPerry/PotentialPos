package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.potential.pos.data.ShopQr;
import com.potential.pos.databinding.ActivityInventoryBinding;

public class InventoryActivity extends AppCompatActivity {

    private ActivityInventoryBinding b;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityInventoryBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        getWindow().setStatusBarColor(ContextCompat.getColor(this, R.color.chrome));
        b.toolbar.setNavigationOnClickListener(v -> finish());
    }

    @Override
    protected void onResume() {
        super.onResume();
        buildMenu();
    }

    private void buildMenu() {
        b.menuContainer.removeAllViews();

        addRow("Products", "Names, prices, barcodes", null,
                new Intent(this, ProductListActivity.class));

        addRow("Payment QR", "The code customers scan",
                ShopQr.isConfigured(this) ? ShopQr.label(this) : "Not set",
                new Intent(this, QrSetupActivity.class));

        addComingSoon("Receiving", "Record a delivery");
        addComingSoon("Stock adjustment", "Spoilage, damage, staff use");
        addComingSoon("Stock count", "Count the shelf, fix the system");
        addComingSoon("Suppliers", "Who you buy from");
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
        badgeView.setText("Soon");
        badgeView.setVisibility(View.VISIBLE);

        row.setAlpha(0.45f);
        row.setClickable(false);
        b.menuContainer.addView(row);
    }
}