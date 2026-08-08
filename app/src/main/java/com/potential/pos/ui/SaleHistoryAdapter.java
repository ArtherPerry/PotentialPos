package com.potential.pos.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.R;
import com.potential.pos.data.dao.SaleHistoryRow;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.databinding.ItemSaleHistoryRowBinding;
import com.potential.pos.money.Kyat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SaleHistoryAdapter extends RecyclerView.Adapter<SaleHistoryAdapter.VH> {

    public interface OnRowTapped {
        void onRowTapped(SaleHistoryRow row);
    }

    private final List<SaleHistoryRow> rows = new ArrayList<>();
    private final OnRowTapped listener;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());

    public SaleHistoryAdapter(OnRowTapped listener) {
        this.listener = listener;
    }

    public void submit(List<SaleHistoryRow> newRows) {
        rows.clear();
        rows.addAll(newRows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemSaleHistoryRowBinding b = ItemSaleHistoryRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        SaleHistoryRow row = rows.get(position);
        SaleEntity sale = row.sale;
        android.content.Context context = holder.b.getRoot().getContext();

        holder.b.rowReceiptNo.setText(sale.receiptNo);

        boolean isRefunded = SaleEntity.STATUS_REFUNDED.equals(sale.status);
        boolean isRefund = SaleEntity.STATUS_REFUND_OF.equals(sale.status);
        if (isRefunded || isRefund) {
            holder.b.rowStatusBadge.setVisibility(android.view.View.VISIBLE);
            holder.b.rowStatusBadge.setText(isRefunded
                    ? R.string.sale_status_refunded : R.string.sale_status_refund);
            holder.b.rowStatusBadge.setTextColor(ContextCompat.getColor(context,
                    isRefunded ? R.color.danger : R.color.amber));
        } else {
            holder.b.rowStatusBadge.setVisibility(android.view.View.GONE);
        }

        String time = timeFormat.format(new java.util.Date(sale.completedAt));
        String tenderMethod = row.tenderMethod == null ? "" : row.tenderMethod;
        String cashierName = row.cashierName == null ? "" : row.cashierName;
        holder.b.rowMeta.setText(context.getString(R.string.sales_history_row_meta,
                time, row.itemCount, tenderMethod, cashierName));

        holder.b.rowTotal.setText(Kyat.formatWithSymbol(sale.total));
        holder.b.rowTotal.setTextColor(ContextCompat.getColor(context,
                sale.total < 0 ? R.color.danger : R.color.ink));

        holder.b.getRoot().setOnClickListener(v -> listener.onRowTapped(row));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemSaleHistoryRowBinding b;

        VH(ItemSaleHistoryRowBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
