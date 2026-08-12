package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.SaleDetail;
import com.potential.pos.data.SaleRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.SettingRepository;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.databinding.ActivitySaleDetailBinding;
import com.potential.pos.model.User;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * An on-screen receipt for one sale, with a Refund action. No printing here
 * — see DESIGN.md §6, out of scope for this step.
 */
public class SaleDetailActivity extends AppCompatActivity {

    private static final String TAG = "SaleDetailActivity";

    public static final String EXTRA_SALE_ID = "sale_id";

    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault());

    private ActivitySaleDetailBinding b;
    private SaleRepository saleRepository;
    private SettingRepository settingRepository;
    private User currentUser;
    private long saleId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivitySaleDetailBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndFloatingButton(b.getRoot(), b.toolbar, b.btnRefund);

        currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }

        saleId = getIntent().getLongExtra(EXTRA_SALE_ID, 0);
        if (saleId == 0) {
            finish();
            return;
        }

        saleRepository = new SaleRepository(this);
        settingRepository = new SettingRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());
        b.btnRefund.setOnClickListener(v -> showRefundDialog());

        loadShopName();
        loadDetail();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void loadShopName() {
        settingRepository.get("shop_name", setting -> {
            String name = setting == null || setting.value == null ? "" : setting.value.trim();
            b.shopName.setText(name);
            b.shopName.setVisibility(name.isEmpty() ? View.GONE : View.VISIBLE);
        }, error -> {
            Log.w(TAG, "Shop name load failed", error);
            Snackbar.make(b.getRoot(), R.string.sale_detail_shop_name_error, Snackbar.LENGTH_LONG)
                    .show();
        });
    }

    private void loadDetail() {
        saleRepository.saleDetail(saleId, this::render, error -> {
            Snackbar.make(b.getRoot(), R.string.sale_detail_load_error, Snackbar.LENGTH_LONG)
                    .show();
            finish();
        });
    }

    private void render(SaleDetail detail) {
        SaleEntity sale = detail.sale;

        b.receiptNo.setText(sale.receiptNo);
        b.dateTime.setText(DATE_TIME_FORMAT.format(
                Instant.ofEpochMilli(sale.completedAt).atZone(ZoneId.systemDefault())));
        b.cashierName.setText(getString(R.string.receipt_cashier_line, detail.cashierName));

        boolean isRefunded = SaleEntity.STATUS_REFUNDED.equals(sale.status);
        boolean isRefund = SaleEntity.STATUS_REFUND_OF.equals(sale.status);
        if (isRefunded || isRefund) {
            b.statusBadge.setVisibility(View.VISIBLE);
            b.statusBadge.setText(isRefunded
                    ? R.string.sale_status_refunded : R.string.sale_status_refund);
        } else {
            b.statusBadge.setVisibility(View.GONE);
        }

        b.lineList.removeAllViews();
        for (SaleLineEntity line : detail.lines) {
            View row = LayoutInflater.from(this)
                    .inflate(R.layout.item_receipt_line, b.lineList, false);
            ((TextView) row.findViewById(R.id.lineName)).setText(line.productNameSnapshot);
            ((TextView) row.findViewById(R.id.lineQtyPrice)).setText(getString(
                    R.string.receipt_line_qty_price,
                    Qty.format(line.qtyMilli), Kyat.format(line.unitPrice)));
            ((TextView) row.findViewById(R.id.lineTotal)).setText(Kyat.format(line.lineTotal));
            b.lineList.addView(row);
        }

        b.subtotalAmount.setText(Kyat.format(sale.subtotal));
        if (sale.roundingAdjustment == 0) {
            b.roundingRow.setVisibility(View.GONE);
        } else {
            b.roundingRow.setVisibility(View.VISIBLE);
            b.roundingAmount.setText(
                    (sale.roundingAdjustment > 0 ? "+" : "") + Kyat.format(sale.roundingAdjustment));
        }
        b.totalAmount.setText(Kyat.formatWithSymbol(sale.total));

        b.tenderList.removeAllViews();
        for (SaleTenderEntity tender : detail.tenders) {
            View row = LayoutInflater.from(this)
                    .inflate(R.layout.item_receipt_tender, b.tenderList, false);
            ((TextView) row.findViewById(R.id.tenderMethod)).setText(tender.method);
            ((TextView) row.findViewById(R.id.tenderAmount))
                    .setText(Kyat.formatWithSymbol(tender.amount));

            TextView tenderedRow = row.findViewById(R.id.tenderedRow);
            if (SaleTenderEntity.METHOD_CASH.equals(tender.method) && tender.tenderedAmount != null) {
                tenderedRow.setVisibility(View.VISIBLE);
                tenderedRow.setText(getString(R.string.receipt_tendered_change,
                        Kyat.formatWithSymbol(tender.tenderedAmount),
                        Kyat.formatWithSymbol(tender.changeAmount == null ? 0 : tender.changeAmount)));
            } else {
                tenderedRow.setVisibility(View.GONE);
            }

            TextView referenceRow = row.findViewById(R.id.referenceRow);
            if (tender.reference != null && !tender.reference.isEmpty()) {
                referenceRow.setVisibility(View.VISIBLE);
                referenceRow.setText(getString(R.string.receipt_reference, tender.reference));
            } else {
                referenceRow.setVisibility(View.GONE);
            }

            b.tenderList.addView(row);
        }

        boolean canRefund = SaleEntity.STATUS_COMPLETED.equals(sale.status);
        b.btnRefund.setVisibility(canRefund ? View.VISIBLE : View.GONE);
    }

    /**
     * A note is required. The dialog's positive button is overridden after
     * {@code show()} (the standard way to stop an AlertDialog auto-dismissing
     * on invalid input) so an empty note re-prompts instead of closing.
     */
    private void showRefundDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_refund, null);
        EditText noteInput = view.findViewById(R.id.refundNoteInput);
        TextView noteError = view.findViewById(R.id.refundNoteError);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.refund_dialog_title)
                .setView(view)
                .setPositiveButton(R.string.refund_dialog_confirm, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirmButton.setOnClickListener(v -> {
                String note = noteInput.getText() == null
                        ? "" : noteInput.getText().toString().trim();
                if (note.isEmpty()) {
                    noteError.setVisibility(View.VISIBLE);
                    return;
                }
                dialog.dismiss();
                performRefund(note);
            });
        });

        dialog.show();
    }

    private void performRefund(String note) {
        b.btnRefund.setEnabled(false);
        saleRepository.refund(saleId, currentUser, note, refunded -> {
            b.btnRefund.setEnabled(true);
            Snackbar.make(b.getRoot(), R.string.refund_success, Snackbar.LENGTH_LONG).show();
            loadDetail();
        }, error -> {
            b.btnRefund.setEnabled(true);
            Snackbar.make(b.getRoot(), R.string.refund_failed, Snackbar.LENGTH_LONG).show();
        });
    }
}
