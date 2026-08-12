package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ProductRepository;
import com.potential.pos.databinding.ActivityProductListBinding;
import com.potential.pos.model.Product;
import com.potential.pos.ui.Insets;
import com.potential.pos.ui.ProductAdapter;

public class ProductListActivity extends AppCompatActivity {

    private static final String TAG = "ProductListActivity";

    private ActivityProductListBinding b;
    private ProductAdapter adapter;
    private ProductRepository productRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityProductListBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarListAndFloatingButton(b.getRoot(), b.toolbar, b.productList, b.btnAdd);

        productRepository = new ProductRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        adapter = new ProductAdapter(this::openEditor);
        b.productList.setLayoutManager(new LinearLayoutManager(this));
        b.productList.addItemDecoration(
                new DividerItemDecoration(this, DividerItemDecoration.VERTICAL));
        b.productList.setAdapter(adapter);

        b.searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int c, int d) {
                refresh();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        b.btnAdd.setOnClickListener(v -> openEditor(null));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void openEditor(Product product) {
        Intent intent = new Intent(this, ProductEditActivity.class);
        if (product != null) {
            intent.putExtra(ProductEditActivity.EXTRA_PRODUCT_ID, product.id);
        }
        startActivity(intent);
    }

    private void refresh() {
        String query = b.searchBox.getText().toString();
        productRepository.search(query, true, results -> {
            adapter.submit(results);

            boolean empty = results.isEmpty();
            b.emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
            b.productList.setVisibility(empty ? View.GONE : View.VISIBLE);
        }, error -> {
            Log.w(TAG, "Product search failed", error);
            Snackbar.make(b.getRoot(), R.string.product_list_search_error, Snackbar.LENGTH_LONG)
                    .show();
        });
    }
}
