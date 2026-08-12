package com.potential.pos;

import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.ShopQr;
import com.potential.pos.databinding.ActivityQrSetupBinding;
import com.potential.pos.ui.Insets;

public class QrSetupActivity extends AppCompatActivity {

    private ActivityQrSetupBinding b;
    private ActivityResultLauncher<PickVisualMediaRequest> picker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityQrSetupBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndScrollable(b.getRoot(), b.toolbar, b.scrollContent);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        // Photo Picker needs no storage permission on any Android version.
        picker = registerForActivityResult(
                new ActivityResultContracts.PickVisualMedia(),
                uri -> {
                    if (uri != null) {
                        onImagePicked(uri);
                    }
                });

        b.btnPick.setOnClickListener(v -> picker.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));

        b.btnRemove.setOnClickListener(v -> confirmRemove());

        b.inputLabel.setText(ShopQr.label(this));

        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        String label = b.inputLabel.getText().toString().trim();
        ShopQr.setLabel(this, label.isEmpty() ? getString(R.string.qr_setup_default_label) : label);
    }

    private void onImagePicked(Uri uri) {
        if (ShopQr.save(this, uri)) {
            Snackbar.make(b.getRoot(), R.string.qr_setup_saved_message, Snackbar.LENGTH_SHORT).show();
            refresh();
        } else {
            Snackbar.make(b.getRoot(), R.string.qr_setup_read_error,
                    Snackbar.LENGTH_LONG).show();
        }
    }

    private void confirmRemove() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.qr_setup_remove_dialog_title)
                .setMessage(R.string.qr_setup_remove_dialog_message)
                .setPositiveButton(R.string.qr_setup_remove_confirm, (d, w) -> {
                    ShopQr.clear(this);
                    b.inputLabel.setText(R.string.qr_setup_default_label);
                    refresh();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void refresh() {
        boolean configured = ShopQr.isConfigured(this);
        b.btnRemove.setVisibility(configured ? View.VISIBLE : View.GONE);
        b.emptyHint.setVisibility(configured ? View.GONE : View.VISIBLE);
        b.btnPick.setText(configured ? R.string.qr_setup_replace_image : R.string.qr_setup_choose_image);

        if (configured) {
            b.qrPreview.setImageBitmap(BitmapFactory.decodeFile(
                    ShopQr.imageFile(this).getAbsolutePath()));
        } else {
            b.qrPreview.setImageDrawable(null);
        }
    }
}