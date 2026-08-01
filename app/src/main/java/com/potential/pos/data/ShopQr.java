package com.potential.pos.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The shop's static payment QR — KPay, MMQR, or whichever the owner uses.
 *
 * <p>The image is copied into app-private storage rather than referenced by
 * gallery URI. A URI can be revoked when the user clears permissions or
 * deletes the photo, and a payment screen that fails at the counter is worse
 * than a few hundred KB of duplication.
 */
public final class ShopQr {

    private static final String FILE_NAME = "shop_qr.png";
    private static final String PREFS = "shop";
    private static final String KEY_LABEL = "qr_label";

    private ShopQr() {
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    public static boolean isConfigured(Context context) {
        return file(context).exists();
    }

    public static File imageFile(Context context) {
        return file(context);
    }

    /** Copies the chosen image into app storage. Returns false on failure. */
    public static boolean save(Context context, Uri source) {
        try (InputStream in = context.getContentResolver().openInputStream(source);
             OutputStream out = new FileOutputStream(file(context))) {
            if (in == null) {
                return false;
            }
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static void clear(Context context) {
        file(context).delete();
        prefs(context).edit().remove(KEY_LABEL).apply();
    }

    /** Shown to the cashier, e.g. "KBZPay" or "MMQR". */
    public static String label(Context context) {
        return prefs(context).getString(KEY_LABEL, "Shop QR");
    }

    public static void setLabel(Context context, String label) {
        prefs(context).edit().putString(KEY_LABEL, label).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}