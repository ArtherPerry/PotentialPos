package com.potential.pos.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.potential.pos.LoginActivity;
import com.potential.pos.R;
import com.potential.pos.data.Session;
import com.potential.pos.model.User;

/** Account chip and its sheet. Shared by every screen with a toolbar. */
public final class AccountSheet {

    public interface BeforeSignOut {
        /** Return false to cancel; call {@code proceed} yourself when ready. */
        boolean confirm(Runnable proceed);
    }

    private AccountSheet() {
    }

    /** Fills the chip in a toolbar and wires it to open the sheet. */
    public static void attach(Activity activity, View chip, BeforeSignOut guard) {
        User user = Session.current();
        if (user == null) {
            chip.setVisibility(View.GONE);
            return;
        }
        ((TextView) chip.findViewById(R.id.chipInitial)).setText(initial(user));
        ((TextView) chip.findViewById(R.id.chipName)).setText(user.displayName);
        chip.setOnClickListener(v -> show(activity, guard));
    }

    private static void show(Activity activity, BeforeSignOut guard) {
        User user = Session.current();
        if (user == null) {
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View view = LayoutInflater.from(activity).inflate(R.layout.sheet_account, null);
        dialog.setContentView(view);

        ((TextView) view.findViewById(R.id.sheetInitial)).setText(initial(user));
        ((TextView) view.findViewById(R.id.sheetName)).setText(user.displayName);
        ((TextView) view.findViewById(R.id.sheetRole)).setText(user.role.name());

        view.findViewById(R.id.rowSignOut).setOnClickListener(v -> {
            dialog.dismiss();
            Runnable proceed = () -> signOut(activity);
            if (guard == null || guard.confirm(proceed)) {
                proceed.run();
            }
        });

        dialog.show();
    }

    /** Standard confirm dialog. Never sign out silently — it destroys work. */
    public static void confirmThen(Activity activity, String message, Runnable proceed) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.account_sign_out_dialog_title)
                .setMessage(message)
                .setPositiveButton(R.string.account_sign_out_confirm, (d, w) -> proceed.run())
                .setNegativeButton(R.string.account_stay_signed_in, null)
                .show();
    }

    private static void signOut(Activity activity) {
        Session.logout();
        Intent intent = new Intent(activity, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        activity.startActivity(intent);
        activity.finish();
    }

    private static String initial(User user) {
        String name = user.displayName == null ? "" : user.displayName.trim();
        return name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
    }
}