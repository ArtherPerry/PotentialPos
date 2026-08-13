package com.potential.pos;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.snackbar.Snackbar;
import com.potential.pos.data.PotentialDatabase;
import com.potential.pos.data.Session;
import com.potential.pos.data.backup.BackupHeader;
import com.potential.pos.data.backup.BackupNewerSchemaException;
import com.potential.pos.data.backup.BackupRepository;
import com.potential.pos.data.backup.BackupUnsupportedSchemaException;
import com.potential.pos.data.backup.BackupWrongPassphraseException;
import com.potential.pos.data.backup.RestoreCounts;
import com.potential.pos.databinding.ActivityRestoreBinding;
import com.potential.pos.ui.Insets;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;

/**
 * Owner only — "the dangerous half": picks a backup file, shows what it is before asking for
 * anything, and only then allows the destructive replace-everything commit. Reached from {@link
 * BackupActivity}. See DESIGN.md §5.3.
 *
 * <p>Every repository call reopens a fresh {@link InputStream} from the picked {@link Uri} —
 * simpler and safer than trying to keep one stream alive across several async round trips to a
 * background executor.
 */
public class RestoreActivity extends AppCompatActivity {

    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault());

    private ActivityRestoreBinding b;
    private BackupRepository backupRepository;
    private ActivityResultLauncher<String[]> openDocumentLauncher;

    private Uri backupUri;
    private BackupHeader currentHeader;
    private char[] pendingPassphrase;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Insets.enableEdgeToEdge(this);
        b = ActivityRestoreBinding.inflate(getLayoutInflater());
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

        openDocumentLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::onFileChosen);

        b.btnChooseFile.setOnClickListener(v -> openDocumentLauncher.launch(new String[] {"*/*"}));
        b.btnUnlock.setOnClickListener(v -> attemptUnlock());
        b.btnRestore.setOnClickListener(v -> confirmRestore());

        b.inputRestorePassphrase.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                // The text no longer matches whatever was last verified - require re-unlocking
                // rather than let a stale preview sit next to an edited, unverified passphrase.
                b.countsSummary.setVisibility(View.GONE);
                b.btnRestore.setEnabled(false);
            }
        });
    }

    private void returnToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private void onFileChosen(Uri uri) {
        if (uri == null) {
            return;
        }
        backupUri = uri;
        resetState();
        loadHeader();
    }

    private void resetState() {
        currentHeader = null;
        clearPendingPassphrase();
        b.fileInfoCard.setVisibility(View.GONE);
        b.schemaErrorText.setVisibility(View.GONE);
        b.passphraseSection.setVisibility(View.GONE);
        b.unlockError.setVisibility(View.GONE);
        b.inputRestorePassphrase.setText("");
        b.countsSummary.setVisibility(View.GONE);
        b.btnRestore.setEnabled(false);
    }

    private void loadHeader() {
        InputStream in = openStream();
        if (in == null) {
            Snackbar.make(b.getRoot(), R.string.restore_file_read_error, Snackbar.LENGTH_LONG).show();
            return;
        }
        backupRepository.readHeader(in, header -> {
            closeQuietly(in);
            currentHeader = header;
            showFileInfo(header);
            handleSchemaCompatibility(header);
        }, error -> {
            closeQuietly(in);
            Snackbar.make(b.getRoot(), R.string.restore_file_read_error, Snackbar.LENGTH_LONG).show();
        });
    }

    private void showFileInfo(BackupHeader header) {
        b.fileInfoCard.setVisibility(View.VISIBLE);
        String created = DATE_TIME_FORMAT.format(
                Instant.ofEpochMilli(header.createdAtEpochMillis).atZone(ZoneId.systemDefault()));
        b.fileInfoCreated.setText(getString(R.string.restore_file_info_created, created));
        b.fileInfoAppVersion.setText(getString(R.string.restore_file_info_app_version,
                header.appVersionName));
        b.fileInfoEncrypted.setText(header.encrypted
                ? R.string.restore_file_info_encrypted_yes : R.string.restore_file_info_encrypted_no);
    }

    private void handleSchemaCompatibility(BackupHeader header) {
        if (header.schemaVersion > PotentialDatabase.SCHEMA_VERSION) {
            b.schemaErrorText.setText(R.string.restore_schema_newer_error);
            b.schemaErrorText.setVisibility(View.VISIBLE);
            return;
        }
        if (header.schemaVersion < PotentialDatabase.SCHEMA_VERSION) {
            b.schemaErrorText.setText(R.string.restore_schema_older_error);
            b.schemaErrorText.setVisibility(View.VISIBLE);
            return;
        }

        if (header.encrypted) {
            b.passphraseSection.setVisibility(View.VISIBLE);
        } else {
            previewCounts(null);
        }
    }

    private void attemptUnlock() {
        String passphrase = raw(b.inputRestorePassphrase.getText());
        if (passphrase.isEmpty()) {
            b.unlockError.setText(R.string.restore_passphrase_required);
            b.unlockError.setVisibility(View.VISIBLE);
            return;
        }
        b.unlockError.setVisibility(View.GONE);
        b.btnUnlock.setEnabled(false);
        previewCounts(passphrase.toCharArray());
    }

    private void previewCounts(char[] passphrase) {
        InputStream in = openStream();
        if (in == null) {
            b.btnUnlock.setEnabled(true);
            Snackbar.make(b.getRoot(), R.string.restore_file_read_error, Snackbar.LENGTH_LONG).show();
            return;
        }
        backupRepository.previewCounts(in, passphrase, counts -> {
            closeQuietly(in);
            b.btnUnlock.setEnabled(true);
            if (pendingPassphrase != passphrase) {
                zero(pendingPassphrase);
            }
            pendingPassphrase = passphrase;
            showCounts(counts);
        }, error -> {
            closeQuietly(in);
            b.btnUnlock.setEnabled(true);
            zero(passphrase);
            b.unlockError.setText(error instanceof BackupWrongPassphraseException
                    ? R.string.restore_wrong_passphrase : R.string.restore_preview_error);
            b.unlockError.setVisibility(View.VISIBLE);
        });
    }

    private void showCounts(RestoreCounts counts) {
        b.countsSummary.setText(getString(R.string.restore_counts_summary,
                counts.salesCount, counts.productsCount, counts.stockMovementsCount));
        b.countsSummary.setVisibility(View.VISIBLE);
        b.btnRestore.setEnabled(true);
    }

    /** Not a casual OK — the owner has to type the confirmation word before it will do anything. */
    private void confirmRestore() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_restore_confirm, null);
        EditText input = view.findViewById(R.id.restoreConfirmInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.restore_confirm_dialog_title)
                .setView(view)
                .setPositiveButton(R.string.restore_confirm_dialog_button, (d, w) -> performRestore())
                .setNegativeButton(R.string.action_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            confirmButton.setEnabled(false);
            input.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    confirmButton.setEnabled(getString(R.string.restore_confirm_word)
                            .equalsIgnoreCase(s.toString().trim()));
                }
            });
        });

        dialog.show();
    }

    private void performRestore() {
        InputStream in = openStream();
        if (in == null) {
            Snackbar.make(b.getRoot(), R.string.restore_file_read_error, Snackbar.LENGTH_LONG).show();
            return;
        }
        setBusy(true);
        backupRepository.restore(in, pendingPassphrase, unused -> {
            closeQuietly(in);
            zero(pendingPassphrase);
            pendingPassphrase = null;
            onRestoreSuccess();
        }, error -> {
            closeQuietly(in);
            setBusy(false);
            Snackbar.make(b.getRoot(), mapRestoreError(error), Snackbar.LENGTH_LONG).show();
        });
    }

    private void setBusy(boolean busy) {
        b.progressBar.setVisibility(busy ? View.VISIBLE : View.GONE);
        b.btnChooseFile.setEnabled(!busy);
        b.btnUnlock.setEnabled(!busy);
        b.btnRestore.setEnabled(!busy);
    }

    /**
     * The restored database has different users, and the current session's user id may not
     * exist in it - the session is never trusted to keep working past a restore.
     */
    private void onRestoreSuccess() {
        Session.logout();
        Toast.makeText(this, R.string.restore_success, Toast.LENGTH_LONG).show();
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private static int mapRestoreError(Exception error) {
        if (error instanceof BackupWrongPassphraseException) {
            return R.string.restore_wrong_passphrase;
        }
        if (error instanceof BackupNewerSchemaException
                || error instanceof BackupUnsupportedSchemaException) {
            return R.string.restore_schema_mismatch_error;
        }
        return R.string.restore_commit_error;
    }

    private InputStream openStream() {
        if (backupUri == null) {
            return null;
        }
        try {
            return getContentResolver().openInputStream(backupUri);
        } catch (Exception e) {
            return null;
        }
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
            // Nothing meaningful to do about a close failure after the read already finished.
        }
    }

    private static String raw(CharSequence value) {
        return value == null ? "" : value.toString();
    }
}
