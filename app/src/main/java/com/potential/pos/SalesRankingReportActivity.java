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
import com.potential.pos.data.dao.ProductSalesRankingRow;
import com.potential.pos.databinding.ActivitySalesRankingReportBinding;
import com.potential.pos.databinding.ItemSalesRankingRowBinding;
import com.potential.pos.model.User;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;

import java.util.List;

/**
 * Revenue and units disagree on ranking — a cheap fast-mover leads by
 * units, trails by revenue — so both sort modes are exposed, not merged.
 */
public class SalesRankingReportActivity extends AppCompatActivity {

    private ActivitySalesRankingReportBinding b;
    private ReportRepository reportRepository;
    private int windowDays = 30;
    private ReportRepository.SalesRankingSort sort = ReportRepository.SalesRankingSort.REVENUE;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivitySalesRankingReportBinding.inflate(getLayoutInflater());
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
        b.sortRevenue.setOnClickListener(v -> selectSort(ReportRepository.SalesRankingSort.REVENUE));
        b.sortUnits.setOnClickListener(v -> selectSort(ReportRepository.SalesRankingSort.UNITS));

        updateWindowButtons();
        updateSortButtons();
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

    private void selectSort(ReportRepository.SalesRankingSort newSort) {
        sort = newSort;
        updateSortButtons();
        loadReport();
    }

    private void updateWindowButtons() {
        setButtonSelected(b.window7, windowDays == 7);
        setButtonSelected(b.window30, windowDays == 30);
        setButtonSelected(b.window90, windowDays == 90);
    }

    private void updateSortButtons() {
        setButtonSelected(b.sortRevenue, sort == ReportRepository.SalesRankingSort.REVENUE);
        setButtonSelected(b.sortUnits, sort == ReportRepository.SalesRankingSort.UNITS);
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
        reportRepository.productSalesRanking(windowDays, sort, this::render,
                error -> Snackbar.make(b.getRoot(), R.string.sales_ranking_load_error,
                        Snackbar.LENGTH_LONG).show());
    }

    private void render(List<ProductSalesRankingRow> rows) {
        b.rowsContainer.removeAllViews();

        boolean empty = rows.isEmpty();
        b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.rowsContainer.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            return;
        }

        for (ProductSalesRankingRow row : rows) {
            addRow(row);
        }
    }

    private void addRow(ProductSalesRankingRow row) {
        ItemSalesRankingRowBinding rowBinding = ItemSalesRankingRowBinding.inflate(
                LayoutInflater.from(this), b.rowsContainer, false);

        rowBinding.rowName.setText(row.productName);
        rowBinding.rowUnits.setText(Qty.format(row.unitsSoldMilli));
        rowBinding.rowRevenue.setText(Kyat.formatWithSymbol(row.revenue));
        rowBinding.rowCogs.setText(Kyat.formatWithSymbol(row.cogs));
        rowBinding.rowMargin.setText(getString(R.string.sales_ranking_margin_format,
                Kyat.formatWithSymbol(row.marginAmount), row.marginPercent));
        rowBinding.rowMargin.setTextColor(ContextCompat.getColor(this,
                row.marginAmount < 0 ? R.color.danger : R.color.ink));

        b.rowsContainer.addView(rowBinding.getRoot());
    }
}
