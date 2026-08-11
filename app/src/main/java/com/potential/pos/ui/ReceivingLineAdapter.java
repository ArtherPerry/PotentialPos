package com.potential.pos.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.R;
import com.potential.pos.databinding.ItemReceivingLineBinding;
import com.potential.pos.model.ReceivingLine;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ReceivingLineAdapter extends RecyclerView.Adapter<ReceivingLineAdapter.VH> {

    public interface OnLineRemoved {
        void onLineRemoved(ReceivingLine line);
    }

    private final List<ReceivingLine> lines = new ArrayList<>();
    private final OnLineRemoved listener;
    private final DateTimeFormatter expiryFormat =
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault());

    public ReceivingLineAdapter(OnLineRemoved listener) {
        this.listener = listener;
    }

    public void submit(List<ReceivingLine> newLines) {
        lines.clear();
        lines.addAll(newLines);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemReceivingLineBinding b = ItemReceivingLineBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        ReceivingLine line = lines.get(position);
        Context context = holder.b.getRoot().getContext();

        holder.b.lineName.setText(line.product.name);

        String meta = line.expiryDate != null
                ? context.getString(R.string.receiving_line_meta_with_expiry,
                        Qty.format(line.qtyMilli), Kyat.formatWithSymbol(line.unitCostWhole),
                        formatExpiry(line.expiryDate))
                : context.getString(R.string.receiving_line_meta_no_expiry,
                        Qty.format(line.qtyMilli), Kyat.formatWithSymbol(line.unitCostWhole));
        holder.b.lineMeta.setText(meta);

        holder.b.lineTotal.setText(Kyat.formatWithSymbol(line.lineCostWhole()));
        holder.b.btnRemove.setOnClickListener(v -> listener.onLineRemoved(line));
    }

    @Override
    public int getItemCount() {
        return lines.size();
    }

    private String formatExpiry(int yyyymmdd) {
        int year = yyyymmdd / 10000;
        int month = (yyyymmdd / 100) % 100;
        int day = yyyymmdd % 100;
        return LocalDate.of(year, month, day).format(expiryFormat);
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemReceivingLineBinding b;

        VH(ItemReceivingLineBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
