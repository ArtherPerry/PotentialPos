package com.potential.pos.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.R;
import com.potential.pos.data.entity.StockCountLineEntity;
import com.potential.pos.databinding.ItemStockCountLineBinding;
import com.potential.pos.model.Product;
import com.potential.pos.money.Qty;

import java.util.ArrayList;
import java.util.List;

public class StockCountLineAdapter extends RecyclerView.Adapter<StockCountLineAdapter.VH> {

    /** A count line paired with the product it names — resolved client-side, like the receiving basket. */
    public static class Row {
        public final StockCountLineEntity line;
        public final Product product;

        public Row(StockCountLineEntity line, Product product) {
            this.line = line;
            this.product = product;
        }
    }

    public interface OnRowTapped {
        void onRowTapped(Row row);
    }

    private final List<Row> rows = new ArrayList<>();
    private final OnRowTapped listener;

    public StockCountLineAdapter(OnRowTapped listener) {
        this.listener = listener;
    }

    public void submit(List<Row> newRows) {
        rows.clear();
        rows.addAll(newRows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemStockCountLineBinding b = ItemStockCountLineBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Row row = rows.get(position);
        Context context = holder.b.getRoot().getContext();

        holder.b.rowName.setText(row.product.name);
        holder.b.rowSystemQty.setText(context.getString(R.string.stock_count_system_qty,
                Qty.format(row.line.systemQtyMilli)));

        if (row.line.countedQtyMilli == null) {
            holder.b.rowCountedQty.setText(R.string.stock_count_not_counted);
            holder.b.rowCountedQty.setTextColor(ContextCompat.getColor(context, R.color.ink_faint));
            holder.b.rowVariance.setVisibility(View.GONE);
        } else {
            holder.b.rowCountedQty.setText(Qty.format(row.line.countedQtyMilli));
            holder.b.rowCountedQty.setTextColor(ContextCompat.getColor(context, R.color.ink));

            long variance = row.line.varianceMilli == null ? 0 : row.line.varianceMilli;
            if (variance == 0) {
                holder.b.rowVariance.setVisibility(View.GONE);
            } else {
                holder.b.rowVariance.setVisibility(View.VISIBLE);
                holder.b.rowVariance.setText((variance > 0 ? "+" : "") + Qty.format(variance));
                holder.b.rowVariance.setTextColor(ContextCompat.getColor(context,
                        variance > 0 ? R.color.accent : R.color.danger));
            }
        }

        holder.b.getRoot().setOnClickListener(v -> listener.onRowTapped(row));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemStockCountLineBinding b;

        VH(ItemStockCountLineBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
