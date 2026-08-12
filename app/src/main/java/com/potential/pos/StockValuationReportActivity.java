package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ReportRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.StockValuationResult;
import com.potential.pos.data.dao.StockValuationRow;
import com.potential.pos.databinding.ActivityStockValuationReportBinding;
import com.potential.pos.databinding.ItemStockValuationRowBinding;
import com.potential.pos.model.User;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;

/** What the shelf is worth, valued at each product's moving average cost. */
public class StockValuationReportActivity extends AppCompatActivity {

    private ActivityStockValuationReportBinding b;
    private ReportRepository reportRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityStockValuationReportBinding.inflate(getLayoutInflater());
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
        loadReport();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void loadReport() {
        reportRepository.stockValuationReport(this::render,
                error -> Snackbar.make(b.getRoot(), R.string.stock_valuation_load_error,
                        Snackbar.LENGTH_LONG).show());
    }

    private void render(StockValuationResult result) {
        b.summaryCost.setText(Kyat.formatWithSymbol(result.totals.totalCostValue));
        b.summaryRetail.setText(Kyat.formatWithSymbol(result.totals.totalRetailValue));
        b.summaryMargin.setText(Kyat.formatWithSymbol(result.totals.totalMargin));

        b.rowsContainer.removeAllViews();

        boolean empty = result.rows.isEmpty();
        b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.rowsContainer.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            return;
        }

        for (StockValuationRow row : result.rows) {
            addRow(row);
        }
    }

    private void addRow(StockValuationRow row) {
        ItemStockValuationRowBinding rowBinding = ItemStockValuationRowBinding.inflate(
                LayoutInflater.from(this), b.rowsContainer, false);

        rowBinding.rowName.setText(row.productName);
        rowBinding.rowQty.setText(Qty.format(row.stockQtyMilli));
        rowBinding.rowAvgCost.setText(Kyat.formatWithSymbol(row.avgUnitCost));
        rowBinding.rowCostValue.setText(Kyat.formatWithSymbol(row.costValue));
        rowBinding.rowRetailValue.setText(Kyat.formatWithSymbol(row.retailValue));

        b.rowsContainer.addView(rowBinding.getRoot());
    }
}
