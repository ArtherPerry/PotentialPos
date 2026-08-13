package com.potential.pos;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.BackupHistory;
import com.potential.pos.data.Session;
import com.potential.pos.data.backup.BackupRepository;
import com.potential.pos.data.security.PasswordHasher;
import com.potential.pos.databinding.ActivityBackupBinding;
import com.potential.pos.ui.Insets;

import java.io.Closeable;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;

/**
 * Owner only — creates a backup and links to {@link RestoreActivity}. Reached from the Inventory
 * menu. See DESIGN.md §5.3.
 *
 * <p>The encryption switch does not itself collect a passphrase — turning it on only sets what
 * happens the next time a backup is actually created, since the passphrase is never stored and
 * there is nowhere to hold it safely between a switch flip and an unrelated later tap. The
 * "typed twice, with the loss warning" ceremony the switch requires happens at {@link
 * #startCreateBackup()}, at the moment it is actually used, not when the switch moves.
 */
public class BackupActivity extends AppCompatActivity {

    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault());
    private static final DateTimeFormatter FILE_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault());

    private ActivityBackupBinding b;
    private BackupRepository backupRepository;
    private ActivityResultLauncher<String> createDocumentLauncher;
    private char[] pendingPassphrase;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityBackupBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        Insets.applyToolbarAndScrollable(b.getRoot(), b.toolbar, b.scrollContent);

        if (Session.current() == null) {
            returnToLogin();
            return;
        }
        if (!Session.isOwner()) {
            startActivity(new Intent(this, HubActivity.class));
            finish();
            return;
        }

        backupRepository = new BackupRepository(this);

        b.toolbar.setNavigationOnClickListener(v -> finish());

        createDocumentLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/octet-stream"),
                this::onBackupFileChosen);

        b.switchEncrypt.setOnCheckedChangeListener((button, checked) -> {
            if (!checked) {
                confirmDisableEncryption(button);
            }
        });

        b.btnCreateBackup.setOnClickListener(v -> startCreateBackup());
        b.btnGoToRestore.setOnClickListener(v ->
                startActivity(new Intent(this, RestoreActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLastBackupInfo();
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void refreshLastBackupInfo() {
        long at = BackupHistory.lastBackupAtEpochMillis(this);
        if (at == 0L) {
            b.lastBackupInfo.setText(R.string.backup_last_backup_none);
            return;
        }
        String date = DATE_TIME_FORMAT.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
        String size = formatSize(BackupHistory.lastBackupSizeBytes(this));
        b.lastBackupInfo.setText(getString(R.string.backup_last_backup_info, date, size));
    }

    /**
     * Reverting the switch on cancel keeps "unchecked" always meaning "the owner confirmed
     * this", never a transient UI state a stray tap could leave behind.
     */
    private void confirmDisableEncryption(CompoundButton button) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_disable_encryption_title)
                .setMessage(R.string.backup_disable_encryption_message)
                .setPositiveButton(R.string.backup_disable_encryption_confirm, null)
                .setNegativeButton(R.string.action_cancel, (d, w) -> button.setChecked(true))
                .setOnCancelListener(d -> button.setChecked(true))
                .show();
    }

    private void startCreateBackup() {
        if (b.switchEncrypt.isChecked()) {
            showPassphraseDialog();
        } else {
            confirmPlaintextBackup();
        }
    }

    private void confirmPlaintextBackup() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.backup_plaintext_confirm_title)
                .setMessage(R.string.backup_plaintext_confirm_message)
                .setPositiveButton(R.string.backup_plaintext_confirm_button, (d, w) -> {
                    pendingPassphrase = null;
                    launchFilePicker();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    /** Typed twice, with a plain statement that losing it means losing the backup for good. */
    private void showPassphraseDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_backup_passphrase, null);
        EditText passphraseInput = view.findViewById(R.id.passphraseInput);
        EditText confirmInput = view.findViewById(R.id.confirmPassphraseInput);
        TextView errorText = view.findViewById(R.id.passphraseError);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.backup_passphrase_dialog_title)
                .setView(view)
                .setPositiveButton(R.string.backup_passphrase_dialog_confirm, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirmButton.setOnClickListener(v -> {
                String passphrase = raw(passphraseInput.getText());
                String confirmPassphrase = raw(confirmInput.getText());

                if (passphrase.length() < PasswordHasher.MIN_PASSWORD_LENGTH) {
                    errorText.setText(getString(R.string.backup_passphrase_too_short,
                            PasswordHasher.MIN_PASSWORD_LENGTH));
                    errorText.setVisibility(View.VISIBLE);
                    return;
                }
                if (!passphrase.equals(confirmPassphrase)) {
                    errorText.setText(R.string.backup_passphrase_mismatch);
                    errorText.setVisibility(View.VISIBLE);
                    return;
                }

                pendingPassphrase = passphrase.toCharArray();
                dialog.dismiss();
                launchFilePicker();
            });
        });

        dialog.show();
    }

    private void launchFilePicker() {
        String filename = "potential-backup-" + FILE_DATE_FORMAT.format(LocalDate.now()) + ".pbak";
        createDocumentLauncher.launch(filename);
    }

    private void onBackupFileChosen(Uri uri) {
        if (uri == null) {
            clearPendingPassphrase();
            return;
        }

        OutputStream rawOut;
        try {
            rawOut = getContentResolver().openOutputStream(uri);
        } catch (Exception e) {
            rawOut = null;
        }
        if (rawOut == null) {
            clearPendingPassphrase();
            Snackbar.make(b.getRoot(), R.string.backup_create_error, Snackbar.LENGTH_LONG).show();
            return;
        }

        boolean encrypted = pendingPassphrase != null;
        char[] passphrase = pendingPassphrase;
        pendingPassphrase = null;
        CountingOutputStream out = new CountingOutputStream(rawOut);

        b.btnCreateBackup.setEnabled(false);
        backupRepository.export(out, encrypted, passphrase, unused -> {
            b.btnCreateBackup.setEnabled(true);
            closeQuietly(out);
            zero(passphrase);
            BackupHistory.recordBackup(this, System.currentTimeMillis(), out.count);
            refreshLastBackupInfo();
            Snackbar.make(b.getRoot(), R.string.backup_create_success, Snackbar.LENGTH_SHORT).show();
        }, error -> {
            b.btnCreateBackup.setEnabled(true);
            closeQuietly(out);
            zero(passphrase);
            Snackbar.make(b.getRoot(), R.string.backup_create_error, Snackbar.LENGTH_LONG).show();
        });
    }

    private void clearPendingPassphrase() {
        zero(pendingPassphrase);
        pendingPassphrase = null;
    }

    private static void zero(char[] chars) {
        if (chars != null) {
            Arrays.fill(chars, '\0');
        }
    }

    private static void closeQuietly(Closeable closeable) {
        try {
            closeable.close();
        } catch (IOException ignored) {
            // Nothing meaningful to do about a close failure after the write already finished.
        }
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0);
        }
        return String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static String raw(CharSequence value) {
        return value == null ? "" : value.toString();
    }

    private static final class CountingOutputStream extends FilterOutputStream {

        long count;

        CountingOutputStream(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            out.write(b, off, len);
            count += len;
        }
    }
}
