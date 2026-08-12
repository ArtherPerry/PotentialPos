package com.potential.pos;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.Session;
import com.potential.pos.data.UserRepository;
import com.potential.pos.data.security.PasswordHasher;
import com.potential.pos.databinding.ActivityUserEditBinding;
import com.potential.pos.model.User;
import com.potential.pos.ui.Insets;

/**
 * Owner only — create and edit staff/owner accounts. Reset password and
 * deactivate/reactivate are separate explicit actions, not fields on this
 * form; see {@link #showResetPasswordDialog()} and {@link #confirmToggleActive()}.
 */
public class UserEditActivity extends AppCompatActivity {

    public static final String EXTRA_USER_ID = "user_id";

    private ActivityUserEditBinding b;
    private UserRepository userRepository;
    private User currentUser;
    private long userId;
    private boolean targetActive = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityUserEditBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndFloatingButton(b.getRoot(), b.toolbar, b.btnSave);

        currentUser = Session.current();
        if (currentUser == null) {
            returnToLogin();
            return;
        }
        if (!currentUser.isOwner()) {
            startActivity(new Intent(this, HubActivity.class));
            finish();
            return;
        }

        userRepository = new UserRepository(this);
        userId = getIntent().getLongExtra(EXTRA_USER_ID, 0);
        boolean isCreate = userId == 0;

        b.toolbar.setTitle(isCreate ? R.string.user_edit_title_new : R.string.user_edit_title_edit);
        b.toolbar.setNavigationOnClickListener(v -> finish());

        if (isCreate) {
            // The first OWNER already exists from first-run setup — this screen is mostly
            // for adding staff, so that's the more useful default.
            b.roleStaff.setChecked(true);
            b.passwordSection.setVisibility(View.VISIBLE);
        } else {
            b.passwordSection.setVisibility(View.GONE);
            // Identifies the account; old sales reference the user id, not the display name.
            b.inputUsername.setEnabled(false);

            b.btnResetPassword.setVisibility(View.VISIBLE);
            b.btnResetPassword.setOnClickListener(v -> showResetPasswordDialog());
            b.btnToggleActive.setVisibility(View.VISIBLE);
            b.btnToggleActive.setOnClickListener(v -> confirmToggleActive());

            userRepository.byId(userId, existing -> {
                if (existing == null) {
                    Snackbar.make(b.getRoot(), R.string.user_load_error, Snackbar.LENGTH_LONG).show();
                    finish();
                    return;
                }
                b.inputDisplayName.setText(existing.displayName);
                b.inputUsername.setText(existing.username);
                (existing.role == User.Role.OWNER ? b.roleOwner : b.roleStaff).setChecked(true);
                targetActive = existing.active;
                renderToggleActiveButton();
            }, error -> {
                Snackbar.make(b.getRoot(), R.string.user_load_error, Snackbar.LENGTH_LONG).show();
                finish();
            });
        }

        b.btnSave.setOnClickListener(v -> save());
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void save() {
        hideError();

        String displayName = text(b.inputDisplayName.getText());
        if (displayName.isEmpty()) {
            b.inputDisplayName.setError(getString(R.string.user_display_name_required));
            b.inputDisplayName.requestFocus();
            return;
        }

        User.Role role = b.roleOwner.isChecked() ? User.Role.OWNER : User.Role.STAFF;

        if (userId == 0) {
            String username = text(b.inputUsername.getText());
            if (username.isEmpty()) {
                b.inputUsername.setError(getString(R.string.setup_username_required));
                b.inputUsername.requestFocus();
                return;
            }
            String password = raw(b.inputPassword.getText());
            String confirmPassword = raw(b.inputConfirmPassword.getText());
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

            b.btnSave.setEnabled(false);
            userRepository.create(username, displayName, role, password, created -> {
                Snackbar.make(b.getRoot(), R.string.user_saved, Snackbar.LENGTH_SHORT).show();
                b.getRoot().postDelayed(this::finish, 400);
            }, error -> {
                b.btnSave.setEnabled(true);
                showError(error instanceof IllegalStateException
                        ? R.string.setup_username_taken : R.string.setup_error_generic);
            });
        } else {
            b.btnSave.setEnabled(false);
            userRepository.update(userId, displayName, role, updated -> {
                Snackbar.make(b.getRoot(), R.string.user_saved, Snackbar.LENGTH_SHORT).show();
                b.getRoot().postDelayed(this::finish, 400);
            }, error -> {
                b.btnSave.setEnabled(true);
                showError(error instanceof IllegalStateException
                        ? R.string.user_demote_last_owner_error : R.string.user_save_error);
            });
        }
    }

    private void renderToggleActiveButton() {
        boolean isSelf = userId == currentUser.id;
        if (targetActive && isSelf) {
            b.btnToggleActive.setEnabled(false);
            b.btnToggleActive.setText(R.string.user_toggle_active_self_disabled);
            b.btnToggleActive.setTextColor(ContextCompat.getColor(this, R.color.ink_faint));
        } else if (targetActive) {
            b.btnToggleActive.setEnabled(true);
            b.btnToggleActive.setText(R.string.user_toggle_active_deactivate);
            b.btnToggleActive.setTextColor(ContextCompat.getColor(this, R.color.danger));
        } else {
            b.btnToggleActive.setEnabled(true);
            b.btnToggleActive.setText(R.string.user_toggle_active_reactivate);
            b.btnToggleActive.setTextColor(ContextCompat.getColor(this, R.color.ink));
        }
    }

    private void confirmToggleActive() {
        String name = text(b.inputDisplayName.getText());
        if (targetActive) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.user_deactivate_title)
                    .setMessage(getString(R.string.user_deactivate_message, name))
                    .setPositiveButton(R.string.user_deactivate_confirm, (d, w) -> toggleActive(false))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.user_reactivate_title)
                    .setMessage(getString(R.string.user_reactivate_message, name))
                    .setPositiveButton(R.string.user_reactivate_confirm, (d, w) -> toggleActive(true))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show();
        }
    }

    private void toggleActive(boolean active) {
        b.btnToggleActive.setEnabled(false);
        userRepository.setActive(userId, active, currentUser.id, unused -> {
            targetActive = active;
            renderToggleActiveButton();
        }, error -> {
            renderToggleActiveButton();
            if (error instanceof IllegalStateException) {
                Snackbar.make(b.getRoot(), R.string.user_deactivate_last_owner_error,
                        Snackbar.LENGTH_LONG).show();
            } else {
                Snackbar.make(b.getRoot(), R.string.user_toggle_active_error,
                        Snackbar.LENGTH_LONG).show();
            }
        });
    }

    /**
     * The owner can never read the old password — only set a new one. {@code
     * user_reset_password_message} says so plainly, including the consequence: setting a new
     * password lets the owner log in as this user until they change it themselves.
     */
    private void showResetPasswordDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_reset_password, null);
        EditText newPasswordInput = view.findViewById(R.id.newPasswordInput);
        EditText confirmNewPasswordInput = view.findViewById(R.id.confirmNewPasswordInput);
        TextView errorText = view.findViewById(R.id.resetPasswordError);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.user_reset_password_title)
                .setView(view)
                .setPositiveButton(R.string.user_reset_password_confirm, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirmButton.setOnClickListener(v -> {
                String newPassword = raw(newPasswordInput.getText());
                String confirmNewPassword = raw(confirmNewPasswordInput.getText());

                if (newPassword.length() < PasswordHasher.MIN_PASSWORD_LENGTH) {
                    errorText.setText(R.string.setup_password_too_short);
                    errorText.setVisibility(View.VISIBLE);
                    return;
                }
                if (!newPassword.equals(confirmNewPassword)) {
                    errorText.setText(R.string.setup_password_mismatch);
                    errorText.setVisibility(View.VISIBLE);
                    return;
                }

                confirmButton.setEnabled(false);
                userRepository.changePassword(userId, newPassword, unused -> {
                    dialog.dismiss();
                    if (userId == currentUser.id) {
                        // The owner just reset their own password — the session predates the
                        // change, so it must not be trusted to keep working past this point.
                        Session.logout();
                        Intent intent = new Intent(this, LoginActivity.class);
                        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                        finish();
                    } else {
                        Snackbar.make(b.getRoot(), R.string.user_password_reset_success,
                                Snackbar.LENGTH_LONG).show();
                    }
                }, error -> {
                    confirmButton.setEnabled(true);
                    Snackbar.make(b.getRoot(), R.string.user_password_reset_error,
                            Snackbar.LENGTH_LONG).show();
                });
            });
        });

        dialog.show();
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
