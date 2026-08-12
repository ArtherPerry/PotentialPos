package com.potential.pos;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ExpiryReportResult;
import com.potential.pos.data.ReportRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.dao.ExpiryReportRow;
import com.potential.pos.databinding.ActivityExpiryReportBinding;
import com.potential.pos.databinding.ItemExpiryRowBinding;
import com.potential.pos.databinding.ItemReportSectionHeaderBinding;
import com.potential.pos.model.User;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * The most important report in the app — decision support, not compliance.
 * Ranked by value at risk (see {@code ReportDao#expiryReport}), never by
 * date alone, with already-expired stock always shown first regardless of
 * value. Reports only; never suggests a discount.
 */
public class ExpiryReportActivity extends AppCompatActivity {

    private ActivityExpiryReportBinding b;
    private ReportRepository reportRepository;
    private int windowDays = 60;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityExpiryReportBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndScrollable(b.getRoot(), b.toolbar, b.scrollContent);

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

        reportRepository = new ReportRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());
        b.window7.setOnClickListener(v -> selectWindow(7));
        b.window30.setOnClickListener(v -> selectWindow(30));
        b.window60.setOnClickListener(v -> selectWindow(60));
        b.window90.setOnClickListener(v -> selectWindow(90));

        updateWindowButtons();
        loadReport();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void selectWindow(int days) {
        windowDays = days;
        updateWindowButtons();
        loadReport();
    }

    private void updateWindowButtons() {
        setButtonSelected(b.window7, windowDays == 7);
        setButtonSelected(b.window30, windowDays == 30);
        setButtonSelected(b.window60, windowDays == 60);
        setButtonSelected(b.window90, windowDays == 90);
    }

    private void setButtonSelected(MaterialButton button, boolean selected) {
        if (selected) {
            button.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.accent)));
            button.setTextColor(ContextCompat.getColor(this, R.color.on_accent));
            button.setStrokeWidth(0);
        } else {
            button.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.card)));
            button.setTextColor(ContextCompat.getColor(this, R.color.ink));
            button.setStrokeColor(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.hairline)));
        }
    }

    private void loadReport() {
        reportRepository.expiryReport(windowDays, this::render,
                error -> Snackbar.make(b.getRoot(), R.string.expiry_report_load_error,
                        Snackbar.LENGTH_LONG).show());
    }

    private void render(ExpiryReportResult result) {
        b.summaryUnits.setText(Qty.format(result.totals.totalQtyMilli));
        b.summaryCost.setText(Kyat.formatWithSymbol(result.totals.totalCostValue));
        b.summaryRetail.setText(Kyat.formatWithSymbol(result.totals.totalRetailValue));

        b.sectionsContainer.removeAllViews();

        boolean empty = result.rows.isEmpty();
        b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.emptyState.setText(getString(R.string.expiry_report_empty, windowDays));
        b.sectionsContainer.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            return;
        }

        List<ExpiryReportRow> expired = new ArrayList<>();
        List<ExpiryReportRow> expiringSoon = new ArrayList<>();
        for (ExpiryReportRow row : result.rows) {
            if (row.expiryDate < result.todayDate) {
                expired.add(row);
            } else {
                expiringSoon.add(row);
            }
        }

        if (!expired.isEmpty()) {
            addSectionHeader(R.string.expiry_report_section_expired);
            for (ExpiryReportRow row : expired) {
                addRow(row, result.todayDate);
            }
        }
        if (!expiringSoon.isEmpty()) {
            addSectionHeader(R.string.expiry_report_section_expiring_soon);
            for (ExpiryReportRow row : expiringSoon) {
                addRow(row, result.todayDate);
            }
        }
    }

    private void addSectionHeader(int stringRes) {
        ItemReportSectionHeaderBinding header = ItemReportSectionHeaderBinding.inflate(
                LayoutInflater.from(this), b.sectionsContainer, false);
        header.getRoot().setText(stringRes);
        b.sectionsContainer.addView(header.getRoot());
    }

    private void addRow(ExpiryReportRow row, int todayDate) {
        ItemExpiryRowBinding rowBinding = ItemExpiryRowBinding.inflate(
                LayoutInflater.from(this), b.sectionsContainer, false);

        int daysUntil = daysUntilExpiry(row.expiryDate, todayDate);
        rowBinding.rowName.setText(row.productName);
        rowBinding.rowDaysBadge.setText(formatDaysBadge(daysUntil));
        rowBinding.rowDaysBadge.setTextColor(ContextCompat.getColor(this,
                daysUntil < 0 ? R.color.danger : R.color.amber));

        rowBinding.rowQty.setText(Qty.format(row.qtyRemainingMilli));
        rowBinding.rowCostValue.setText(Kyat.formatWithSymbol(row.costValue));
        rowBinding.rowRetailValue.setText(Kyat.formatWithSymbol(row.retailValue));

        b.sectionsContainer.addView(rowBinding.getRoot());
    }

    private static int daysUntilExpiry(int expiryYyyymmdd, int todayYyyymmdd) {
        return (int) ChronoUnit.DAYS.between(toLocalDate(todayYyyymmdd), toLocalDate(expiryYyyymmdd));
    }

    private static LocalDate toLocalDate(int yyyymmdd) {
        return LocalDate.of(yyyymmdd / 10000, (yyyymmdd / 100) % 100, yyyymmdd % 100);
    }

    private String formatDaysBadge(int daysUntil) {
        if (daysUntil < 0) {
            return getString(R.string.expiry_report_days_expired, Math.abs(daysUntil));
        }
        if (daysUntil == 0) {
            return getString(R.string.expiry_report_days_today);
        }
        return getString(R.string.expiry_report_days_remaining, daysUntil);
    }
}
