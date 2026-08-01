package com.potential.pos.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.databinding.ItemCartLineBinding;
import com.potential.pos.model.CartLine;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;

import java.util.List;

public class CartAdapter extends RecyclerView.Adapter<CartAdapter.VH> {

    public interface OnQtyChanged {
        void onQtyChanged(CartLine line, long deltaMilli);
    }

    private final List<CartLine> lines;
    private final OnQtyChanged listener;

    public CartAdapter(List<CartLine> lines, OnQtyChanged listener) {
        this.lines = lines;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemCartLineBinding b = ItemCartLineBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        CartLine line = lines.get(position);
        holder.b.lineName.setText(line.product.name);
        holder.b.lineUnitPrice.setText(
                Kyat.format(line.product.price) + " × " + Qty.format(line.qtyMilli));
        holder.b.lineQty.setText(Qty.format(line.qtyMilli));
        holder.b.lineTotal.setText(Kyat.format(line.lineTotal()));

        holder.b.btnPlus.setOnClickListener(v -> listener.onQtyChanged(line, Qty.ONE));
        holder.b.btnMinus.setOnClickListener(v -> listener.onQtyChanged(line, -Qty.ONE));
    }

    @Override
    public int getItemCount() {
        return lines.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemCartLineBinding b;

        VH(ItemCartLineBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}