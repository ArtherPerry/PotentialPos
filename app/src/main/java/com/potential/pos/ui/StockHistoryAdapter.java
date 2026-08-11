package com.potential.pos.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.R;
import com.potential.pos.data.dao.StockMovementHistoryRow;
import com.potential.pos.data.entity.StockMovementEntity;
import com.potential.pos.databinding.ItemStockHistoryRowBinding;
import com.potential.pos.money.Qty;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class StockHistoryAdapter extends RecyclerView.Adapter<StockHistoryAdapter.VH> {

    private final List<StockMovementHistoryRow> rows = new ArrayList<>();
    private final DateTimeFormatter dateFormat =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault());

    public void submit(List<StockMovementHistoryRow> newRows) {
        rows.clear();
        rows.addAll(newRows);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemStockHistoryRowBinding b = ItemStockHistoryRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        StockMovementHistoryRow row = rows.get(position);
        StockMovementEntity movement = row.movement;
        Context context = holder.b.getRoot().getContext();

        holder.b.rowType.setText(typeLabel(context, movement.type));
        holder.b.rowDate.setText(dateFormat.format(
                Instant.ofEpochMilli(movement.createdAt).atZone(ZoneId.systemDefault())));

        holder.b.rowQty.setText((movement.qtyMilli > 0 ? "+" : "") + Qty.format(movement.qtyMilli));
        holder.b.rowQty.setTextColor(ContextCompat.getColor(context,
                movement.qtyMilli < 0 ? R.color.danger : R.color.ink));

        holder.b.rowBalance.setText(context.getString(R.string.stock_history_balance,
                Qty.format(movement.balanceAfterMilli)));

        String userName = row.userName == null ? "" : row.userName;
        if (movement.note != null && !movement.note.isEmpty()) {
            holder.b.rowUserNote.setText(context.getString(R.string.stock_history_user_note,
                    userName, movement.note));
        } else {
            holder.b.rowUserNote.setText(userName);
        }
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    private static String typeLabel(Context context, String type) {
        if (StockMovementEntity.TYPE_RECEIVE.equals(type)) {
            return context.getString(R.string.stock_history_type_receive);
        } else if (StockMovementEntity.TYPE_SALE.equals(type)) {
            return context.getString(R.string.stock_history_type_sale);
        } else if (StockMovementEntity.TYPE_SALE_RETURN.equals(type)) {
            return context.getString(R.string.stock_history_type_sale_return);
        } else if (StockMovementEntity.TYPE_COUNT_CORRECTION.equals(type)) {
            return context.getString(R.string.stock_history_type_count_correction);
        } else if (StockMovementEntity.TYPE_EXPIRED.equals(type)) {
            return context.getString(R.string.stock_history_type_expired);
        } else if (StockMovementEntity.TYPE_DAMAGED.equals(type)) {
            return context.getString(R.string.stock_history_type_damaged);
        } else if (StockMovementEntity.TYPE_STAFF_USE.equals(type)) {
            return context.getString(R.string.stock_history_type_staff_use);
        } else if (StockMovementEntity.TYPE_MISSING.equals(type)) {
            return context.getString(R.string.stock_history_type_missing);
        } else if (StockMovementEntity.TYPE_FOUND.equals(type)) {
            return context.getString(R.string.stock_history_type_found);
        }
        return type;
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemStockHistoryRowBinding b;

        VH(ItemStockHistoryRowBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
