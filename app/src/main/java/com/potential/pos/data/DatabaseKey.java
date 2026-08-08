package com.potential.pos.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Owns the SQLCipher database passphrase. The passphrase itself is never
 * written to disk in the clear: it is generated once, wrapped with an
 * AndroidKeyStore AES-GCM key, and the ciphertext is stored in
 * EncryptedSharedPreferences. See DESIGN.md section 5.1.
 *
 * <p>{@code setUserAuthenticationRequired(false)} is deliberate — this is a
 * POS that must open unattended after a reboot, not a screen protected by
 * biometrics.
 */
public final class DatabaseKey {

    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String WRAP_KEY_ALIAS = "potential_db_wrap_key";
    private static final String PREFS_FILE = "potential_db_key_prefs";
    private static final String PREF_CIPHERTEXT = "wrapped_passphrase";
    private static final String PREF_IV = "wrap_iv";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int PASSPHRASE_LENGTH_BYTES = 32;

    private DatabaseKey() {
    }

    /**
     * Returns the database passphrase, generating and wrapping a new one on
     * first call. Subsequent calls unwrap the stored ciphertext.
     */
    @NonNull
    public static byte[] getOrCreatePassphrase(@NonNull Context context) throws DatabaseKeyException {
        SharedPreferences prefs = encryptedPrefs(context);
        String wrappedB64 = prefs.getString(PREF_CIPHERTEXT, null);
        String ivB64 = prefs.getString(PREF_IV, null);

        SecretKey wrapKey = getOrCreateWrapKey();

        if (wrappedB64 != null && ivB64 != null) {
            return unwrap(wrapKey, wrappedB64, ivB64);
        }
        return createAndStore(prefs, wrapKey);
    }

    private static byte[] createAndStore(SharedPreferences prefs, SecretKey wrapKey)
            throws DatabaseKeyException {
        byte[] passphrase = new byte[PASSPHRASE_LENGTH_BYTES];
        new SecureRandom().nextBytes(passphrase);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, wrapKey);
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(passphrase);

            boolean stored = prefs.edit()
                    .putString(PREF_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                    .putString(PREF_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                    .commit();
            if (!stored) {
                throw new DatabaseKeyException("Failed to persist wrapped database passphrase", null);
            }
            return passphrase;
        } catch (GeneralSecurityException e) {
            throw new DatabaseKeyException("Failed to wrap new database passphrase", e);
        }
    }

    private static byte[] unwrap(SecretKey wrapKey, String wrappedB64, String ivB64)
            throws DatabaseKeyException {
        try {
            byte[] ciphertext = Base64.decode(wrappedB64, Base64.NO_WRAP);
            byte[] iv = Base64.decode(ivB64, Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            return cipher.doFinal(ciphertext);
        } catch (KeyPermanentlyInvalidatedException e) {
            throw new DatabaseKeyInvalidatedException(
                    "AndroidKeyStore wrapping key was permanently invalidated; the "
                            + "existing database passphrase cannot be recovered", e);
        } catch (GeneralSecurityException e) {
            throw new DatabaseKeyException("Failed to unwrap database passphrase", e);
        }
    }

    private static SecretKey getOrCreateWrapKey() throws DatabaseKeyException {
        try {
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER);
            keyStore.load(null);

            if (keyStore.containsAlias(WRAP_KEY_ALIAS)) {
                KeyStore.SecretKeyEntry entry =
                        (KeyStore.SecretKeyEntry) keyStore.getEntry(WRAP_KEY_ALIAS, null);
                return entry.getSecretKey();
            }

            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                    WRAP_KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(false)
                    .build();
            generator.init(spec);
            return generator.generateKey();
        } catch (GeneralSecurityException | IOException e) {
            throw new DatabaseKeyException("Failed to access AndroidKeyStore wrapping key", e);
        }
    }

    private static SharedPreferences encryptedPrefs(Context context) throws DatabaseKeyException {
        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            return EncryptedSharedPreferences.create(
                    context,
                    PREFS_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        } catch (GeneralSecurityException | IOException e) {
            throw new DatabaseKeyException("Failed to open encrypted preferences", e);
        }
    }
}
