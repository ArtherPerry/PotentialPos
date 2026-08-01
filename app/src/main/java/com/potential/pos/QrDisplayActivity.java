package com.potential.pos;

import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatActivity;

import com.potential.pos.data.ShopQr;
import com.potential.pos.databinding.ActivityQrDisplayBinding;
import com.potential.pos.money.Kyat;

/** Turned toward the customer. Maximum brightness, no chrome. */
public class QrDisplayActivity extends AppCompatActivity {

    public static final String EXTRA_AMOUNT = "amount";

    private ActivityQrDisplayBinding b;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityQrDisplayBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        // A dim screen behind a phone camera in a bright shop is a real
        // failure mode. Force full brightness while this screen is open.
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.screenBrightness = 1.0f;
        getWindow().setAttributes(params);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFFFFFFFF);

        long amount = getIntent().getLongExtra(EXTRA_AMOUNT, 0);
        b.qrAmount.setText(Kyat.formatWithSymbol(amount));
        b.qrLabel.setText(ShopQr.label(this));

        b.qrImage.setImageBitmap(BitmapFactory.decodeFile(
                ShopQr.imageFile(this).getAbsolutePath()));

        b.btnDone.setOnClickListener(v -> finish());
    }
}