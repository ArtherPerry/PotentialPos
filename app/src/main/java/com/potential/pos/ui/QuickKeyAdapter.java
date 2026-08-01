package com.potential.pos.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.databinding.ItemQuickKeyBinding;
import com.potential.pos.model.Product;
import com.potential.pos.money.Kyat;

import java.util.ArrayList;
import java.util.List;

public class QuickKeyAdapter extends RecyclerView.Adapter<QuickKeyAdapter.VH> {

    public interface OnProductTapped {
        void onProductTapped(Product product);
    }

    private final List<Product> items = new ArrayList<>();
    private final OnProductTapped listener;

    public QuickKeyAdapter(OnProductTapped listener) {
        this.listener = listener;
    }

    public void submit(List<Product> products) {
        items.clear();
        items.addAll(products);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemQuickKeyBinding b = ItemQuickKeyBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Product p = items.get(position);
        holder.b.tileName.setText(p.name);
        holder.b.tilePrice.setText(Kyat.format(p.price));
        holder.b.getRoot().setOnClickListener(v -> listener.onProductTapped(p));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemQuickKeyBinding b;

        VH(ItemQuickKeyBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}