package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ReportRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.dao.LowStockRow;
import com.potential.pos.databinding.ActivityLowStockReportBinding;
import com.potential.pos.databinding.ItemLowStockRowBinding;
import com.potential.pos.databinding.ItemReportSectionHeaderBinding;
import com.potential.pos.model.User;
import com.potential.pos.money.Qty;
import com.potential.pos.ui.Insets;

import java.util.ArrayList;
import java.util.List;

/**
 * Negative-stock rows are a data problem (receiving lagging a sale), not a
 * reorder signal — see {@code ReportDao#lowStockReport}. Kept in their own
 * section, always first, rather than interleaved by shortfall size.
 */
public class LowStockReportActivity extends AppCompatActivity {

    private ActivityLowStockReportBinding b;
    private ReportRepository reportRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityLowStockReportBinding.inflate(getLayoutInflater());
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
        reportRepository.lowStockReport(this::render,
                error -> Snackbar.make(b.getRoot(), R.string.low_stock_load_error,
                        Snackbar.LENGTH_LONG).show());
    }

    private void render(List<LowStockRow> rows) {
        b.sectionsContainer.removeAllViews();

        boolean empty = rows.isEmpty();
        b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.sectionsContainer.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            return;
        }

        List<LowStockRow> negative = new ArrayList<>();
        List<LowStockRow> belowReorder = new ArrayList<>();
        for (LowStockRow row : rows) {
            if (row.stockQtyMilli < 0) {
                negative.add(row);
            } else {
                belowReorder.add(row);
            }
        }

        if (!negative.isEmpty()) {
            addSectionHeader(R.string.low_stock_section_negative);
            for (LowStockRow row : negative) {
                addRow(row);
            }
        }
        if (!belowReorder.isEmpty()) {
            addSectionHeader(R.string.low_stock_section_reorder);
            for (LowStockRow row : belowReorder) {
                addRow(row);
            }
        }
    }

    private void addSectionHeader(int stringRes) {
        ItemReportSectionHeaderBinding header = ItemReportSectionHeaderBinding.inflate(
                LayoutInflater.from(this), b.sectionsContainer, false);
        header.getRoot().setText(stringRes);
        b.sectionsContainer.addView(header.getRoot());
    }

    private void addRow(LowStockRow row) {
        ItemLowStockRowBinding rowBinding = ItemLowStockRowBinding.inflate(
                LayoutInflater.from(this), b.sectionsContainer, false);

        boolean negative = row.stockQtyMilli < 0;
        rowBinding.rowName.setText(row.productName);
        rowBinding.rowCurrentQty.setText(Qty.format(row.stockQtyMilli));
        rowBinding.rowCurrentQty.setTextColor(ContextCompat.getColor(this,
                negative ? R.color.danger : R.color.ink));
        rowBinding.rowReorderLevel.setText(Qty.format(row.reorderLevelMilli));
        rowBinding.rowShortfall.setText(Qty.format(row.shortfallMilli));

        b.sectionsContainer.addView(rowBinding.getRoot());
    }
}
