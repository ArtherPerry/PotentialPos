package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.Session;
import com.potential.pos.databinding.ActivityHubBinding;
import com.potential.pos.model.User;
import com.potential.pos.ui.AccountSheet;

public class HubActivity extends AppCompatActivity {

    private ActivityHubBinding b;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityHubBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        getWindow().setStatusBarColor(
                ContextCompat.getColor(this, R.color.accent_dark));

        User user = Session.current();
        if (user == null) {
            returnToLogin();
            return;
        }

        b.greeting.setText(user.displayName);

        boolean owner = Session.isOwner();
        b.btnInventory.setVisibility(owner ? View.VISIBLE : View.GONE);
        b.btnReports.setVisibility(owner ? View.VISIBLE : View.GONE);

        b.btnSale.setOnClickListener(v ->
                startActivity(new Intent(this, SaleActivity.class)));

        b.btnInventory.setOnClickListener(v ->
                startActivity(new Intent(this, InventoryActivity.class)));

        b.btnReports.setOnClickListener(v -> Snackbar.make(b.getRoot(),
                R.string.reports_not_ready, Snackbar.LENGTH_LONG).show());

        AccountSheet.attach(this, b.userChip.getRoot(), null);
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}