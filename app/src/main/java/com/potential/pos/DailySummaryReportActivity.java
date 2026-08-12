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
import com.potential.pos.data.ReportRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.dao.DailySummaryRow;
import com.potential.pos.databinding.ActivityDailySummaryReportBinding;
import com.potential.pos.databinding.ItemDailySummaryRowBinding;
import com.potential.pos.model.User;
import com.potential.pos.money.Kyat;
import com.potential.pos.ui.Insets;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * What the owner reconciles the drawer against. Cash/digital totals, the
 * refund outflow and the rounding cost are kept as separate figures — see
 * {@code ReportDao#dailySummaryReport} — with {@code netTotal} the only
 * column that nets them.
 */
public class DailySummaryReportActivity extends AppCompatActivity {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault());

    private ActivityDailySummaryReportBinding b;
    private ReportRepository reportRepository;
    private int windowDays = 7;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityDailySummaryReportBinding.inflate(getLayoutInflater());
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
        reportRepository.dailySummaryReport(windowDays, this::render,
                error -> Snackbar.make(b.getRoot(), R.string.daily_summary_load_error,
                        Snackbar.LENGTH_LONG).show());
    }

    private void render(List<DailySummaryRow> rows) {
        b.rowsContainer.removeAllViews();

        boolean empty = rows.isEmpty();
        b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.rowsContainer.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            return;
        }

        for (DailySummaryRow row : rows) {
            addRow(row);
        }
    }

    private void addRow(DailySummaryRow row) {
        ItemDailySummaryRowBinding rowBinding = ItemDailySummaryRowBinding.inflate(
                LayoutInflater.from(this), b.rowsContainer, false);

        rowBinding.rowDate.setText(toLocalDate(row.businessDate).format(DATE_FORMAT));
        rowBinding.rowSaleCount.setText(String.valueOf(row.saleCount));
        rowBinding.rowCash.setText(Kyat.formatWithSymbol(row.cashTotal));
        rowBinding.rowDigital.setText(Kyat.formatWithSymbol(row.digitalTotal));
        rowBinding.rowRefund.setText(Kyat.formatWithSymbol(row.refundTotal));
        rowBinding.rowRounding.setText(Kyat.formatWithSymbol(row.roundingTotal));
        rowBinding.rowNet.setText(Kyat.formatWithSymbol(row.netTotal));
        rowBinding.rowNet.setTextColor(ContextCompat.getColor(this,
                row.netTotal < 0 ? R.color.danger : R.color.ink));

        b.rowsContainer.addView(rowBinding.getRoot());
    }

    private static LocalDate toLocalDate(int yyyymmdd) {
        return LocalDate.of(yyyymmdd / 10000, (yyyymmdd / 100) % 100, yyyymmdd % 100);
    }
}
