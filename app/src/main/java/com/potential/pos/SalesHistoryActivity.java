package com.potential.pos;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.SaleRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.dao.DailySummary;
import com.potential.pos.data.dao.SaleHistoryRow;
import com.potential.pos.databinding.ActivitySalesHistoryBinding;
import com.potential.pos.model.User;
import com.potential.pos.money.Kyat;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.SaleHistoryAdapter;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Sales for one business date. STAFF see only their own; OWNER sees
 * everyone's — enforced in {@link SaleRepository}, not here.
 */
public class SalesHistoryActivity extends AppCompatActivity {

    private static final String TAG = "SalesHistoryActivity";

    private ActivitySalesHistoryBinding b;
    private SaleRepository saleRepository;
    private User currentUser;
    private SaleHistoryAdapter adapter;

    private LocalDate selectedDate = LocalDate.now();
    private final DateTimeFormatter dateLabelFormat =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivitySalesHistoryBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndScrollable(b.getRoot(), b.toolbar, b.salesList);
        Insets.applyBottomInset(b.emptyState);

        currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }

        saleRepository = new SaleRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        adapter = new SaleHistoryAdapter(row -> {
            Intent intent = new Intent(this, SaleDetailActivity.class);
            intent.putExtra(SaleDetailActivity.EXTRA_SALE_ID, row.sale.id);
            startActivity(intent);
        });
        b.salesList.setLayoutManager(new LinearLayoutManager(this));
        b.salesList.setAdapter(adapter);

        b.btnPrevDay.setOnClickListener(v -> {
            selectedDate = selectedDate.minusDays(1);
            refresh();
        });
        b.btnNextDay.setOnClickListener(v -> {
            selectedDate = selectedDate.plusDays(1);
            refresh();
        });
        b.dateLabel.setOnClickListener(v -> showDatePicker());

        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentUser == null) {
            return;
        }
        refresh();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void showDatePicker() {
        new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            selectedDate = LocalDate.of(year, month + 1, dayOfMonth);
            refresh();
        }, selectedDate.getYear(), selectedDate.getMonthValue() - 1, selectedDate.getDayOfMonth())
                .show();
    }

    private void refresh() {
        b.dateLabel.setText(selectedDate.format(dateLabelFormat));

        int businessDate = selectedDate.getYear() * 10000
                + selectedDate.getMonthValue() * 100 + selectedDate.getDayOfMonth();

        saleRepository.historyForDate(currentUser, businessDate, rows -> {
            adapter.submit(rows);
            boolean empty = rows.isEmpty();
            b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
            b.salesList.setVisibility(empty ? View.GONE : View.VISIBLE);
        }, error -> Snackbar.make(b.getRoot(), R.string.sales_history_load_error,
                Snackbar.LENGTH_LONG).show());

        saleRepository.summaryForDate(currentUser, businessDate, this::renderSummary,
                error -> {
                    Log.w(TAG, "Summary load failed", error);
                    Snackbar.make(b.getRoot(), R.string.sales_history_load_error,
                            Snackbar.LENGTH_LONG).show();
                });
    }

    private void renderSummary(DailySummary summary) {
        b.summarySalesCount.setText(String.valueOf(summary.saleCount));
        b.summaryCashTotal.setText(Kyat.formatWithSymbol(summary.cashTotal));
        b.summaryDigitalTotal.setText(Kyat.formatWithSymbol(summary.digitalTotal));
        b.summaryRefundTotal.setText(Kyat.formatWithSymbol(summary.refundTotal));
    }
}
