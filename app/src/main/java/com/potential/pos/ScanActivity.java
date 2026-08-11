package com.potential.pos;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.OptIn;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import com.potential.pos.databinding.ActivityScanBinding;
import com.potential.pos.ui.Insets;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Camera barcode scanner. Returns the scanned value as {@link #EXTRA_BARCODE}. */
public class ScanActivity extends AppCompatActivity {

    public static final String EXTRA_BARCODE = "barcode";

    private ActivityScanBinding b;
    private ExecutorService analysisExecutor;
    private BarcodeScanner scanner;
    private ActivityResultLauncher<String> permissionLauncher;

    /** Guards against the analyser firing several times for one physical scan. */
    private volatile boolean delivered = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityScanBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndFloatingButton(b.getRoot(), b.toolbar, b.btnManual);
        // Full-bleed black background - the default light (dark-icon) nav bar would be invisible.
        Insets.setBarAppearance(this, b.getRoot(), false, false);

        analysisExecutor = Executors.newSingleThreadExecutor();

        // Retail barcodes only. Narrowing the format list makes detection
        // faster and avoids picking up stray QR codes on packaging.
        scanner = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                        Barcode.FORMAT_EAN_13,
                        Barcode.FORMAT_EAN_8,
                        Barcode.FORMAT_UPC_A,
                        Barcode.FORMAT_UPC_E,
                        Barcode.FORMAT_CODE_128,
                        Barcode.FORMAT_CODE_39,
                        Barcode.FORMAT_ITF)
                .build());

        b.toolbar.setNavigationOnClickListener(v -> finish());
        b.btnManual.setOnClickListener(v -> promptManualEntry());

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        showCamera();
                    } else {
                        showPermissionPanel();
                    }
                });

        b.btnGrant.setOnClickListener(v ->
                permissionLauncher.launch(Manifest.permission.CAMERA));

        if (hasCameraPermission()) {
            showCamera();
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void showPermissionPanel() {
        b.permissionPanel.setVisibility(View.VISIBLE);
    }

    private void showCamera() {
        b.permissionPanel.setVisibility(View.GONE);
        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                bindCamera(future.get());
            } catch (Exception e) {
                showPermissionPanel();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bindCamera(ProcessCameraProvider provider) {
        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(b.preview.getSurfaceProvider());

        ImageAnalysis analysis = new ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();
        analysis.setAnalyzer(analysisExecutor, this::analyse);

        provider.unbindAll();
        provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA,
                preview, analysis);
    }

    @OptIn(markerClass = ExperimentalGetImage.class)
    private void analyse(ImageProxy proxy) {
        if (delivered || proxy.getImage() == null) {
            proxy.close();
            return;
        }
        InputImage image = InputImage.fromMediaImage(
                proxy.getImage(), proxy.getImageInfo().getRotationDegrees());

        scanner.process(image)
                .addOnSuccessListener(barcodes -> {
                    for (Barcode barcode : barcodes) {
                        String value = barcode.getRawValue();
                        if (value != null && !value.trim().isEmpty()) {
                            deliver(value.trim());
                            return;
                        }
                    }
                })
                .addOnCompleteListener(task -> proxy.close());
    }

    private void deliver(String barcode) {
        if (delivered) {
            return;
        }
        delivered = true;

        // Short vibration confirms the scan without the cashier looking up.
        b.getRoot().performHapticFeedback(
                android.view.HapticFeedbackConstants.CONFIRM);

        Intent result = new Intent();
        result.putExtra(EXTRA_BARCODE, barcode);
        setResult(RESULT_OK, result);
        finish();
    }

    /** Fallback for damaged barcodes, and the only route on an emulator. */
    private void promptManualEntry() {
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint(R.string.scan_manual_dialog_hint);

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        android.widget.FrameLayout wrapper = new android.widget.FrameLayout(this);
        wrapper.setPadding(pad, pad / 2, pad, 0);
        wrapper.addView(input);

        new AlertDialog.Builder(this)
                .setTitle(R.string.scan_manual_dialog_title)
                .setView(wrapper)
                .setPositiveButton(R.string.scan_manual_dialog_confirm, (d, w) -> {
                    String value = input.getText().toString().trim();
                    if (!value.isEmpty()) {
                        deliver(value);
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (analysisExecutor != null) {
            analysisExecutor.shutdown();
        }
        if (scanner != null) {
            scanner.close();
        }
    }
}