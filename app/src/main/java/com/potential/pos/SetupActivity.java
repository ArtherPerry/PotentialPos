package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import com.potential.pos.data.Session;
import com.potential.pos.data.SettingRepository;
import com.potential.pos.data.UserRepository;
import com.potential.pos.data.security.PasswordHasher;
import com.potential.pos.databinding.ActivitySetupBinding;
import com.potential.pos.model.User;
import com.potential.pos.ui.Insets;

/**
 * First-run only: shown by LoginActivity when there are zero users. Creates
 * the owner account and the shop name setting. There is no seeded default
 * account and no default password — this repo is public.
 */
public class SetupActivity extends AppCompatActivity {

    private ActivitySetupBinding b;
    private UserRepository userRepository;
    private SettingRepository settingRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivitySetupBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyHeroAndScrollable(b.getRoot(), b.heroText, b.cardContent);

        userRepository = new UserRepository(this);
        settingRepository = new SettingRepository(this);

        b.btnCreate.setOnClickListener(v -> attemptCreate());
    }

    private void attemptCreate() {
        hideError();

        String shopName = text(b.inputShopName.getText());
        String ownerName = text(b.inputOwnerName.getText());
        String username = text(b.inputUsername.getText());
        String password = raw(b.inputPassword.getText());
        String confirmPassword = raw(b.inputConfirmPassword.getText());

        if (shopName.isEmpty()) {
            b.inputShopName.setError(getString(R.string.setup_shop_name_required));
            b.inputShopName.requestFocus();
            return;
        }
        if (ownerName.isEmpty()) {
            b.inputOwnerName.setError(getString(R.string.setup_owner_name_required));
            b.inputOwnerName.requestFocus();
            return;
        }
        if (username.isEmpty()) {
            b.inputUsername.setError(getString(R.string.setup_username_required));
            b.inputUsername.requestFocus();
            return;
        }
        if (password.length() < PasswordHasher.MIN_PASSWORD_LENGTH) {
            b.inputPassword.setError(getString(R.string.setup_password_too_short));
            b.inputPassword.requestFocus();
            return;
        }
        if (!password.equals(confirmPassword)) {
            b.inputConfirmPassword.setError(getString(R.string.setup_password_mismatch));
            b.inputConfirmPassword.requestFocus();
            return;
        }

        setBusy(true);
        userRepository.create(username, ownerName, User.Role.OWNER, password,
                user -> settingRepository.upsert("shop_name", shopName,
                        unused -> {
                            Session.login(user);
                            startActivity(new Intent(this, HubActivity.class));
                            finish();
                        },
                        error -> {
                            setBusy(false);
                            showError(R.string.setup_error_generic);
                        }),
                error -> {
                    setBusy(false);
                    if (error instanceof IllegalStateException) {
                        showError(R.string.setup_username_taken);
                    } else {
                        showError(R.string.setup_error_generic);
                    }
                });
    }

    private void setBusy(boolean busy) {
        b.btnCreate.setEnabled(!busy);
    }

    private void showError(int stringRes) {
        b.errorMessage.setText(stringRes);
        b.errorMessage.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        b.errorMessage.setVisibility(View.GONE);
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }

    /** Unlike {@link #text}, does not trim — a leading/trailing space in a password is intentional. */
    private static String raw(CharSequence value) {
        return value == null ? "" : value.toString();
    }
}
