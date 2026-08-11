package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.tabs.TabLayout;
import com.potential.pos.data.PosSettings;
import com.potential.pos.databinding.ActivityTenderBinding;
import com.potential.pos.money.CashRounding;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.RoundingMode;
import com.potential.pos.ui.Insets;

public class TenderActivity extends AppCompatActivity {

    public static final String EXTRA_SUBTOTAL = "subtotal";
    public static final String EXTRA_METHOD = "method";
    public static final String EXTRA_PAID = "paid";
    public static final String EXTRA_CHANGE = "change";
    public static final String EXTRA_TENDERED = "tendered";

    /** Hardcoded for the prototype. Becomes a setting in Phase 1. */
    private static final RoundingMode ROUNDING = RoundingMode.NEAREST_50;

    public static final String EXTRA_REFERENCE = "reference";

    private ActivityTenderBinding b;

    private long subtotal;
    private boolean cashSelected = true;
    private long tendered;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityTenderBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndBottomBar(b.getRoot(), b.toolbar, b.confirmBar);

        subtotal = getIntent().getLongExtra(EXTRA_SUBTOTAL, 0);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        b.tenderTabs.addTab(b.tenderTabs.newTab().setText(R.string.tender_tab_cash));
        b.tenderTabs.addTab(b.tenderTabs.newTab().setText(R.string.tender_tab_kpay));
        b.tenderTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                cashSelected = tab.getPosition() == 0;
                tendered = 0;
                b.tenderedInput.setText("");
                refresh();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });

        b.btnExact.setOnClickListener(v -> setTendered(amountDue()));
        b.btnNote500.setOnClickListener(v -> setTendered(tendered + PosSettings.NOTE_500));
        b.btnNote1000.setOnClickListener(v -> setTendered(tendered + PosSettings.NOTE_1000));
        b.btnNote5000.setOnClickListener(v -> setTendered(tendered + PosSettings.NOTE_5000));
        b.btnNote10000.setOnClickListener(v -> setTendered(tendered + PosSettings.NOTE_10000));
        b.btnClearTendered.setOnClickListener(v -> setTendered(0));

        b.tenderedInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String text = s.toString();
                long parsed;
                try {
                    parsed = text.trim().isEmpty() ? 0 : Kyat.parse(text);
                } catch (IllegalArgumentException e) {
                    parsed = 0;
                }
                tendered = parsed;
                refresh();
            }
        });
        b.btnShowQr.setOnClickListener(v -> {
            android.content.Intent intent = new android.content.Intent(this, QrDisplayActivity.class);
            intent.putExtra(QrDisplayActivity.EXTRA_AMOUNT, amountDue());
            startActivity(intent);
        });

        b.btnConfirm.setOnClickListener(v -> confirm());

        refresh();
    }

    /**
     * Rounding applies to cash only. A digital payment can be any exact amount,
     * so rounding it would discard money for no reason.
     */
    private long amountDue() {
        return cashSelected
                ? CashRounding.round(subtotal, PosSettings.CASH_ROUNDING)
                : subtotal;
    }

    private long roundingAdjustment() {
        return cashSelected
                ? CashRounding.adjustment(subtotal, PosSettings.CASH_ROUNDING)
                : 0;
    }

    private void setTendered(long value) {
        tendered = Math.max(0, value);
        b.tenderedInput.setText(tendered == 0 ? "" : Kyat.format(tendered));
        b.tenderedInput.setSelection(b.tenderedInput.getText().length());
    }

    private void refresh() {
        long due = amountDue();
        b.amountDue.setText(Kyat.formatWithSymbol(due));

        long adjustment = roundingAdjustment();
        if (adjustment == 0) {
            b.roundingRow.setVisibility(View.GONE);
        } else {
            b.roundingRow.setVisibility(View.VISIBLE);
            b.roundingAmount.setText(
                    (adjustment > 0 ? "+" : "") + Kyat.format(adjustment));
        }

        b.cashPanel.setVisibility(cashSelected ? View.VISIBLE : View.GONE);
        b.digitalPanel.setVisibility(cashSelected ? View.GONE : View.VISIBLE);

        if (cashSelected) {
            long change = tendered - due;
            boolean short_ = change < 0;
            b.changeLabel.setText(short_ ? R.string.tender_short_by : R.string.tender_change_label);
            b.changeAmount.setText(Kyat.formatWithSymbol(Math.abs(change)));
            b.changeAmount.setTextColor(androidx.core.content.ContextCompat.getColor(
                    this, short_ ? R.color.danger : R.color.ink));
            b.btnConfirm.setEnabled(tendered >= due && due > 0);
        } else {
            boolean hasQr = com.potential.pos.data.ShopQr.isConfigured(this);
            b.btnShowQr.setVisibility(hasQr ? View.VISIBLE : View.GONE);
            b.qrMissingHint.setVisibility(hasQr ? View.GONE : View.VISIBLE);
            b.changeLabel.setText(R.string.tender_change_label);
            b.changeAmount.setText(Kyat.formatWithSymbol(0));
            b.changeAmount.setTextColor(androidx.core.content.ContextCompat.getColor(
                    this, R.color.ink));
            b.btnConfirm.setEnabled(due > 0);
        }
    }

    private void confirm() {
        long due = amountDue();
        String reference = b.referenceInput.getText() == null
                ? "" : b.referenceInput.getText().toString().trim();

        Intent result = new Intent();
        result.putExtra(EXTRA_METHOD, cashSelected ? "CASH" : "KPAY");
        result.putExtra(EXTRA_PAID, due);
        result.putExtra(EXTRA_CHANGE, cashSelected ? tendered - due : 0);
        result.putExtra(EXTRA_TENDERED, cashSelected ? tendered : 0);
        result.putExtra(EXTRA_REFERENCE, cashSelected ? "" : reference);
        setResult(RESULT_OK, result);
        finish();
    }
}