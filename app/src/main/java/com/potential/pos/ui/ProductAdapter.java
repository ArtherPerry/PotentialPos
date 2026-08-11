package com.potential.pos.ui;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.potential.pos.R;
import com.potential.pos.databinding.ItemProductRowBinding;
import com.potential.pos.model.Product;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;

import java.util.ArrayList;
import java.util.List;

public class ProductAdapter extends RecyclerView.Adapter<ProductAdapter.VH> {

    public interface OnProductTapped {
        void onProductTapped(Product product);
    }

    private final List<Product> items = new ArrayList<>();
    private final OnProductTapped listener;

    public ProductAdapter(OnProductTapped listener) {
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
        ItemProductRowBinding b = ItemProductRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new VH(b);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Product p = items.get(position);
        holder.b.rowName.setText(p.name);
        holder.b.rowPrice.setText(Kyat.format(p.price));

        android.content.Context context = holder.b.getRoot().getContext();
        holder.b.rowStock.setText(context.getString(R.string.product_row_stock,
                Qty.format(p.stockQtyMilli)));
        holder.b.rowStock.setTextColor(androidx.core.content.ContextCompat.getColor(context,
                p.stockQtyMilli <= 0 ? R.color.danger : R.color.ink_soft));

        StringBuilder meta = new StringBuilder();
        if (p.barcode != null && !p.barcode.isEmpty()) {
            meta.append(p.barcode);
        }
        if (p.unitLabel != null && !p.unitLabel.isEmpty()) {
            if (meta.length() > 0) {
                meta.append("  ·  ");
            }
            meta.append(p.unitLabel);
        }
        if (p.archived) {
            if (meta.length() > 0) {
                meta.append("  ·  ");
            }
            meta.append("Archived");
        }
        holder.b.rowMeta.setText(meta.toString());
        holder.b.rowMeta.setVisibility(meta.length() == 0 ? android.view.View.GONE
                : android.view.View.VISIBLE);

        holder.b.getRoot().setAlpha(p.archived ? 0.45f : 1f);
        holder.b.getRoot().setOnClickListener(v -> listener.onProductTapped(p));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ItemProductRowBinding b;

        VH(ItemProductRowBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}