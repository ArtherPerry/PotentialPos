package com.potential.pos;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.FakeCatalog;
import com.potential.pos.databinding.ActivitySaleBinding;
import com.potential.pos.model.CartLine;
import com.potential.pos.model.Product;
import com.potential.pos.money.CashRounding;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.money.RoundingMode;
import android.content.Intent;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SaleActivity extends AppCompatActivity {

    /** Hardcoded for the prototype. Becomes a setting in Phase 1. */
    private static final RoundingMode ROUNDING = RoundingMode.NEAREST_50;

    private ActivityResultLauncher<Intent> tenderLauncher;

    private ActivitySaleBinding b;
    private final List<CartLine> cart = new ArrayList<>();
    private CartAdapterHolder holder;

    private static class CartAdapterHolder {
        com.potential.pos.ui.CartAdapter cart;
        com.potential.pos.ui.QuickKeyAdapter grid;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivitySaleBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        holder = new CartAdapterHolder();

        holder.cart = new com.potential.pos.ui.CartAdapter(cart, this::changeQty);
        b.cartList.setLayoutManager(new LinearLayoutManager(this));
        b.cartList.setAdapter(holder.cart);

        holder.grid = new com.potential.pos.ui.QuickKeyAdapter(this::addToCart);
        b.quickKeyGrid.setLayoutManager(new GridLayoutManager(this, 3));
        b.quickKeyGrid.setAdapter(holder.grid);
        holder.grid.submit(FakeCatalog.products());

        b.searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int c, int d) {
                filter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        tenderLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    Intent data = result.getData();
                    String method = data.getStringExtra(TenderActivity.EXTRA_METHOD);
                    long paid = data.getLongExtra(TenderActivity.EXTRA_PAID, 0);
                    long change = data.getLongExtra(TenderActivity.EXTRA_CHANGE, 0);

                    String message = "Paid " + Kyat.formatWithSymbol(paid) + " by " + method;
                    if (change > 0) {
                        message += " — change " + Kyat.formatWithSymbol(change);
                    }
                    Snackbar.make(b.getRoot(), message, Snackbar.LENGTH_LONG).show();

                    cart.clear();
                    holder.cart.notifyDataSetChanged();
                    refresh();
                });
        b.btnCharge.setOnClickListener(v -> {
            Intent intent = new Intent(this, TenderActivity.class);
            intent.putExtra(TenderActivity.EXTRA_SUBTOTAL, subtotal());
            tenderLauncher.launch(intent);
        });

        refresh();
    }

    private void filter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Product> all = FakeCatalog.products();
        if (q.isEmpty()) {
            holder.grid.submit(all);
            return;
        }
        List<Product> matches = new ArrayList<>();
        for (Product p : all) {
            if (p.name.toLowerCase(Locale.ROOT).contains(q)) {
                matches.add(p);
            }
        }
        holder.grid.submit(matches);
    }

    private void addToCart(Product product) {
        for (int i = 0; i < cart.size(); i++) {
            CartLine line = cart.get(i);
            if (line.product.id == product.id) {
                line.qtyMilli += Qty.ONE;
                holder.cart.notifyItemChanged(i);
                refresh();
                return;
            }
        }
        cart.add(new CartLine(product, Qty.ONE));
        holder.cart.notifyItemInserted(cart.size() - 1);
        b.cartList.scrollToPosition(cart.size() - 1);
        refresh();
    }

    private void changeQty(CartLine line, long deltaMilli) {
        int index = cart.indexOf(line);
        if (index < 0) {
            return;
        }
        line.qtyMilli += deltaMilli;
        if (line.qtyMilli <= 0) {
            cart.remove(index);
            holder.cart.notifyItemRemoved(index);
        } else {
            holder.cart.notifyItemChanged(index);
        }
        refresh();
    }

    private long subtotal() {
        long sum = 0;
        for (CartLine line : cart) {
            sum += line.lineTotal();
        }
        return sum;
    }

    private long roundedTotal() {
        return CashRounding.round(subtotal(), ROUNDING);
    }

    private void refresh() {
        boolean empty = cart.isEmpty();
        b.emptyCart.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.cartList.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.btnCharge.setEnabled(!empty);

        long total = roundedTotal();
        b.totalAmount.setText(Kyat.formatWithSymbol(total));
        b.btnCharge.setText(empty ? "Charge" : "Charge " + Kyat.format(total));
    }
}