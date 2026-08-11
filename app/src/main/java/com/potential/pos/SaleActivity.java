package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.PosSettings;
import com.potential.pos.data.ProductRepository;
import com.potential.pos.data.SaleRepository;
import com.potential.pos.data.Session;
import com.potential.pos.data.entity.SaleEntity;
import com.potential.pos.data.entity.SaleLineEntity;
import com.potential.pos.data.entity.SaleTenderEntity;
import com.potential.pos.databinding.ActivitySaleBinding;
import com.potential.pos.model.CartLine;
import com.potential.pos.model.Product;
import com.potential.pos.model.User;
import com.potential.pos.money.CashRounding;
import com.potential.pos.money.Kyat;
import com.potential.pos.ui.AccountSheet;
import com.potential.pos.ui.CartAdapter;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.QuickKeyAdapter;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public class SaleActivity extends AppCompatActivity {

    private ActivitySaleBinding b;
    private SaleViewModel viewModel;
    private ProductRepository productRepository;
    private SaleRepository saleRepository;
    private User currentUser;

    private CartAdapter cartAdapter;
    private QuickKeyAdapter gridAdapter;
    private ActivityResultLauncher<Intent> tenderLauncher;
    private ActivityResultLauncher<Intent> scanLauncher;

    /** Loaded once per screen visit, off the main thread — see DESIGN.md §4.3. */
    private List<Product> catalogCache = new ArrayList<>();
    /** The hot path at checkout. Never queries the database. */
    private final Map<String, Product> barcodeIndex = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivitySaleBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndBottomSheet(b.getRoot(), b.toolbar, b.bottomSheet, b.mainContent,
                getResources().getDimensionPixelSize(R.dimen.sale_sheet_peek_height));

        currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }

        viewModel = new ViewModelProvider(this).get(SaleViewModel.class);
        productRepository = new ProductRepository(this);
        saleRepository = new SaleRepository(this);

        cartAdapter = new CartAdapter(this::changeQty);
        b.cartList.setLayoutManager(new LinearLayoutManager(this));
        b.cartList.setAdapter(cartAdapter);

        viewModel.getCart().observe(this, lines -> {
            cartAdapter.submit(lines);
            if (!lines.isEmpty()) {
                b.cartList.scrollToPosition(lines.size() - 1);
            }
            refresh();
        });

        gridAdapter = new QuickKeyAdapter(this::addToCart);
        int quickKeyColumns = getResources().getInteger(R.integer.quick_key_columns);
        b.quickKeyGrid.setLayoutManager(new GridLayoutManager(this, quickKeyColumns));
        b.quickKeyGrid.setAdapter(gridAdapter);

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
                    long tendered = data.getLongExtra(TenderActivity.EXTRA_TENDERED, 0);
                    String reference = data.getStringExtra(TenderActivity.EXTRA_REFERENCE);
                    completeSale(method, paid, change, tendered, reference);
                });

        b.btnCharge.setOnClickListener(v -> {
            Intent intent = new Intent(this, TenderActivity.class);
            intent.putExtra(TenderActivity.EXTRA_SUBTOTAL, viewModel.subtotal());
            tenderLauncher.launch(intent);
        });
        if (Session.isOwner()) {
            b.toolbar.setNavigationIcon(R.drawable.ic_back);
            b.toolbar.setNavigationOnClickListener(v -> finish());
        }

        AccountSheet.attach(this, b.userChip.getRoot(), proceed -> {
            if (viewModel.isEmpty()) {
                return true;
            }
            AccountSheet.confirmThen(this,
                    getString(R.string.sale_discard_warning, viewModel.size()),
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

        b.btnHistory.setOnClickListener(v ->
                startActivity(new Intent(this, SalesHistoryActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentUser == null) {
            return;
        }
        loadCatalog();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    /** Reloaded on every resume so edits made in the product screens show up here. */
    private void loadCatalog() {
        productRepository.active(products -> {
            catalogCache = products;
            barcodeIndex.clear();
            for (Product product : products) {
                if (product.barcode != null && !product.barcode.isEmpty()) {
                    barcodeIndex.put(product.barcode, product);
                }
            }
            filter(b.searchBox.getText().toString());
        }, error -> Snackbar.make(b.getRoot(), R.string.sale_catalog_load_error,
                Snackbar.LENGTH_LONG).show());
    }

    private void filter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            gridAdapter.submit(catalogCache);
            return;
        }
        List<Product> matches = new ArrayList<>();
        for (Product p : catalogCache) {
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
        viewModel.addOrIncrement(product);
    }

    private void changeQty(CartLine line, long deltaMilli) {
        viewModel.changeQty(line, deltaMilli);
    }

    private long roundedTotal() {
        return CashRounding.round(viewModel.subtotal(), PosSettings.CASH_ROUNDING);
    }

    private void refresh() {
        boolean empty = viewModel.isEmpty();
        b.emptyCart.setVisibility(empty ? View.VISIBLE : View.GONE);
        b.cartList.setVisibility(empty ? View.GONE : View.VISIBLE);
        b.btnCharge.setEnabled(!empty);

        long total = roundedTotal();
        b.totalAmount.setText(Kyat.formatWithSymbol(total));
        b.btnCharge.setText(empty ? getString(R.string.sale_charge)
                : getString(R.string.sale_charge_with_amount, Kyat.format(total)));
    }

    /**
     * Writes the sale before anything else happens. The cart is only
     * cleared once the write succeeds — a failure keeps the cart intact,
     * shows an error, and lets the cashier retry. A completed transaction
     * is never silently lost.
     */
    private void completeSale(String method, long paid, long change, long tendered,
                               String reference) {
        List<CartLine> lines = viewModel.getCart().getValue();
        if (lines == null || lines.isEmpty()) {
            return;
        }

        long subtotal = viewModel.subtotal();
        boolean isCash = SaleTenderEntity.METHOD_CASH.equals(method);
        long roundingAdjustment = isCash
                ? CashRounding.adjustment(subtotal, PosSettings.CASH_ROUNDING)
                : 0;

        long now = System.currentTimeMillis();
        int businessDate = businessDateFor(now);

        SaleEntity sale = new SaleEntity(0, UUID.randomUUID().toString(), "", 0,
                SaleEntity.STATUS_COMPLETED, null, currentUser.id, now, businessDate,
                subtotal, roundingAdjustment, paid, null);

        List<SaleLineEntity> saleLines = new ArrayList<>(lines.size());
        for (CartLine line : lines) {
            saleLines.add(new SaleLineEntity(0, 0, 0, line.product.id, line.product.name,
                    line.qtyMilli, line.product.price, line.lineTotal()));
        }

        Long tenderedAmount = isCash ? tendered : null;
        Long changeAmount = isCash ? change : null;
        String tenderReference = (reference == null || reference.isEmpty()) ? null : reference;
        List<SaleTenderEntity> tenders = Collections.singletonList(new SaleTenderEntity(
                0, 0, method, paid, tenderedAmount, changeAmount, tenderReference));

        b.btnCharge.setEnabled(false);
        saleRepository.recordSale(sale, saleLines, tenders, recorded -> {
            String message = getString(R.string.sale_paid_message,
                    Kyat.formatWithSymbol(paid), method);
            if (change > 0) {
                message += getString(R.string.sale_change_suffix, Kyat.formatWithSymbol(change));
            }
            if (tenderReference != null) {
                message += getString(R.string.sale_reference_suffix, tenderReference);
            }
            Snackbar.make(b.getRoot(), message, Snackbar.LENGTH_LONG)
                    .setAction(R.string.sale_view_receipt, v -> {
                        Intent intent = new Intent(this, SaleDetailActivity.class);
                        intent.putExtra(SaleDetailActivity.EXTRA_SALE_ID, recorded.id);
                        startActivity(intent);
                    })
                    .show();
            viewModel.clear();
        }, error -> {
            b.btnCharge.setEnabled(!viewModel.isEmpty());
            Snackbar.make(b.getRoot(), R.string.sale_write_failed, Snackbar.LENGTH_LONG).show();
        });
    }

    private static int businessDateFor(long epochMillis) {
        LocalDate date = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
                .toLocalDate();
        return date.getYear() * 10000 + date.getMonthValue() * 100 + date.getDayOfMonth();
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
        Product match = barcodeIndex.get(barcode.trim());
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
