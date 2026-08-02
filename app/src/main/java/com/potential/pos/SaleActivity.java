package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.CatalogStore;
import com.potential.pos.data.PosSettings;
import com.potential.pos.databinding.ActivitySaleBinding;
import com.potential.pos.model.CartLine;
import com.potential.pos.model.Product;
import com.potential.pos.money.CashRounding;
import com.potential.pos.money.Kyat;
import com.potential.pos.money.Qty;
import com.potential.pos.money.RoundingMode;
import com.potential.pos.ui.CartAdapter;
import com.potential.pos.ui.QuickKeyAdapter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SaleActivity extends AppCompatActivity {

    /** Hardcoded for the prototype. Becomes a setting in Phase 1. */
    private static final RoundingMode ROUNDING = RoundingMode.NEAREST_50;

    private ActivitySaleBinding b;
    private final List<CartLine> cart = new ArrayList<>();

    private CartAdapter cartAdapter;
    private QuickKeyAdapter gridAdapter;
    private ActivityResultLauncher<Intent> tenderLauncher;

    private ActivityResultLauncher<Intent> scanLauncher;



    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivitySaleBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        getWindow().setStatusBarColor(
                androidx.core.content.ContextCompat.getColor(this, R.color.chrome));

        cartAdapter = new CartAdapter(cart, this::changeQty);
        b.cartList.setLayoutManager(new LinearLayoutManager(this));
        b.cartList.setAdapter(cartAdapter);

        gridAdapter = new QuickKeyAdapter(this::addToCart);
        int quickKeyColumns = getResources().getInteger(R.integer.quick_key_columns);
        b.quickKeyGrid.setLayoutManager(new GridLayoutManager(this, quickKeyColumns));
        b.quickKeyGrid.setAdapter(gridAdapter);
        gridAdapter.submit(CatalogStore.active());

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
                    String reference = data.getStringExtra(TenderActivity.EXTRA_REFERENCE);
                    String method = data.getStringExtra(TenderActivity.EXTRA_METHOD);
                    long paid = data.getLongExtra(TenderActivity.EXTRA_PAID, 0);
                    long change = data.getLongExtra(TenderActivity.EXTRA_CHANGE, 0);

                    String message = getString(R.string.sale_paid_message,
                            Kyat.formatWithSymbol(paid), method);
                    if (change > 0) {
                        message += getString(R.string.sale_change_suffix,
                                Kyat.formatWithSymbol(change));
                    }
                    if (reference != null && !reference.isEmpty()) {
                        message += getString(R.string.sale_reference_suffix, reference);
                    }
                    Snackbar.make(b.getRoot(), message, Snackbar.LENGTH_LONG).show();

                    cart.clear();
                    cartAdapter.notifyDataSetChanged();
                    refresh();
                });

        b.btnCharge.setOnClickListener(v -> {
            Intent intent = new Intent(this, TenderActivity.class);
            intent.putExtra(TenderActivity.EXTRA_SUBTOTAL, subtotal());
            tenderLauncher.launch(intent);
        });
        if (com.potential.pos.data.Session.isOwner()) {
            b.toolbar.setNavigationIcon(R.drawable.ic_back);
            b.toolbar.setNavigationOnClickListener(v -> finish());
        }

        com.potential.pos.ui.AccountSheet.attach(this, b.userChip.getRoot(), proceed -> {
            if (cart.isEmpty()) {
                return true;
            }
            com.potential.pos.ui.AccountSheet.confirmThen(this,
                    getString(R.string.sale_discard_warning, cart.size()),
                    proceed);
            return false;
        });
        scanLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() != RESULT_OK || result.getData() == null) {
                        return;
                    }
                    String barcode = result.getData().getStringExtra(ScanActivity.EXTRA_BARCODE);
                    handleScan(barcode);
                });

        b.btnScan.setOnClickListener(v ->
                scanLauncher.launch(new Intent(this, ScanActivity.class)));
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        filter(b.searchBox.getText().toString());
    }

    private void filter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Product> all = CatalogStore.active();
        if (q.isEmpty()) {
            gridAdapter.submit(all);
            return;
        }
        List<Product> matches = new ArrayList<>();
        for (Product p : all) {
            boolean nameHit = p.name.toLowerCase(Locale.ROOT).contains(q);
            boolean codeHit = p.barcode != null
                    && p.barcode.toLowerCase(Locale.ROOT).contains(q);
            if (nameHit || codeHit) {
                matches.add(p);
            }
        }
        gridAdapter.submit(matches);
    }

    private void addToCart(Product product) {
        for (int i = 0; i < cart.size(); i++) {
            CartLine line = cart.get(i);
            if (line.product.id == product.id) {
                line.qtyMilli += Qty.ONE;
                cartAdapter.notifyItemChanged(i);
                refresh();
                return;
            }
        }
        cart.add(new CartLine(product, Qty.ONE));
        cartAdapter.notifyItemInserted(cart.size() - 1);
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
            cartAdapter.notifyItemRemoved(index);
        } else {
            cartAdapter.notifyItemChanged(index);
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
        return CashRounding.round(subtotal(), PosSettings.CASH_ROUNDING);
    }

    private void refresh() {
        boolean empty = cart.isEmpty();
        b.emptyCart.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.cartList.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.btnCharge.setEnabled(!empty);

        long total = roundedTotal();
        b.totalAmount.setText(Kyat.formatWithSymbol(total));
        b.btnCharge.setText(empty ? getString(R.string.sale_charge)
                : getString(R.string.sale_charge_with_amount, Kyat.format(total)));
    }
    /**
     * A scan that matches goes straight into the cart. A scan that doesn't is
     * not an error the cashier can fix — cashiers cannot add products — so the
     * barcode goes into the search box and they find the item by name instead.
     */
    private void handleScan(String barcode) {
        if (barcode == null || barcode.trim().isEmpty()) {
            return;
        }
        Product match = CatalogStore.byBarcode(barcode.trim());
        if (match != null) {
            addToCart(match);
            Snackbar.make(b.getRoot(), match.name, Snackbar.LENGTH_SHORT).show();
            return;
        }
        b.searchBox.setText("");
        Snackbar.make(b.getRoot(),
                getString(R.string.sale_barcode_not_found, barcode),
                Snackbar.LENGTH_LONG).show();
        b.searchBox.requestFocus();
    }

}