package com.potential.pos.data.backup;

import androidx.annotation.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The backup file's byte layout. Two layers, always in this order:
 *
 * <ol>
 *   <li>The header — magic, format version, encrypted flag, app version, schema version,
 *       creation timestamp — always written in the clear so restore can identify and describe
 *       a file before asking for a passphrase.</li>
 *   <li>The payload, either plain (flagged, not hidden) or {@code salt ‖ IV ‖ ciphertext ‖ tag}
 *       under AES-256-GCM with a PBKDF2-derived key. Java's GCM {@link Cipher} appends the tag
 *       to the ciphertext on {@code doFinal}, so those two are written as one length-prefixed
 *       block, not two.</li>
 * </ol>
 *
 * <p>Every variable-length field is length-prefixed, so a truncated stream fails with a plain
 * {@link EOFException} (wrapped as {@link BackupCorruptException}) instead of silently
 * misreading whatever bytes happen to follow.
 *
 * <p><b>The {@code schemaVersion} header field is a live tripwire, not just metadata.</b>
 * {@code PotentialDatabase.SCHEMA_VERSION} is 5 today, and schema 5 is the only version any
 * backup has ever been written at — {@code BackupRepository.checkSchemaVersion} refuses anything
 * older with {@code BackupUnsupportedSchemaException}, because there has never been an older
 * backup to test that path against, and no JSON migration path has been built for one. The
 * moment {@code SCHEMA_VERSION} bumps to 6, that stops being theoretical: real schema-5 backups
 * exist in the wild, and restoring one will throw for real. Build the versioned {@code
 * BackupJsonCodec} migration path (or a deliberate decision not to) before shipping that bump —
 * don't let it be discovered by an owner's restore failing instead.
 */
public final class BackupFormat {

    private static final byte[] MAGIC = {'P', 'B', 'A', 'K'};
    public static final int FORMAT_VERSION = 1;

    /** DESIGN.md §5.3: "AES-256-GCM... PBKDF2... at least 200,000 iterations". */
    public static final int PBKDF2_ITERATIONS = 200_000;
    private static final int AES_KEY_LENGTH_BITS = 256;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int SALT_LENGTH_BYTES = 16;

    private BackupFormat() {
    }

    public static void write(OutputStream rawOut, BackupHeader header, byte[] payload,
                              @Nullable char[] passphrase) throws IOException, GeneralSecurityException {
        DataOutputStream out = new DataOutputStream(rawOut);
        out.write(MAGIC);
        out.writeByte(header.formatVersion);
        out.writeBoolean(header.encrypted);
        out.writeUTF(header.appVersionName);
        out.writeInt(header.appVersionCode);
        out.writeInt(header.schemaVersion);
        out.writeLong(header.createdAtEpochMillis);

        if (header.encrypted) {
            if (passphrase == null || passphrase.length == 0) {
                throw new IllegalArgumentException("Encrypted backup requires a passphrase");
            }
            byte[] salt = randomBytes(SALT_LENGTH_BYTES);
            SecretKey key = deriveKey(passphrase, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] ciphertextAndTag = cipher.doFinal(payload);

            writeBlock(out, salt);
            writeBlock(out, iv);
            writeBlock(out, ciphertextAndTag);
        } else {
            writeBlock(out, payload);
        }
        out.flush();
    }

    /** Reads only the header. The stream is left positioned at the start of the payload block. */
    public static BackupHeader readHeader(InputStream rawIn) throws IOException {
        DataInputStream in = new DataInputStream(rawIn);
        try {
            byte[] magic = new byte[MAGIC.length];
            in.readFully(magic);
            if (!Arrays.equals(magic, MAGIC)) {
                throw new BackupCorruptException("Not a Potential POS backup file");
            }
            int formatVersion = in.readUnsignedByte();
            if (formatVersion > FORMAT_VERSION) {
                throw new BackupCorruptException("Backup format version " + formatVersion
                        + " is newer than this app supports (" + FORMAT_VERSION + ")");
            }
            boolean encrypted = in.readBoolean();
            String appVersionName = in.readUTF();
            int appVersionCode = in.readInt();
            int schemaVersion = in.readInt();
            long createdAt = in.readLong();
            return new BackupHeader(formatVersion, encrypted, appVersionName, appVersionCode,
                    schemaVersion, createdAt);
        } catch (EOFException e) {
            throw new BackupCorruptException("Backup file is truncated", e);
        }
    }

    /**
     * Continues reading from wherever {@link #readHeader} left off. {@code passphrase} is
     * ignored (and may be null) when {@code header.encrypted} is false.
     */
    public static byte[] readPayload(InputStream rawIn, BackupHeader header,
                                      @Nullable char[] passphrase)
            throws IOException, GeneralSecurityException {
        DataInputStream in = new DataInputStream(rawIn);
        try {
            if (!header.encrypted) {
                return readBlock(in);
            }
            if (passphrase == null || passphrase.length == 0) {
                throw new IllegalArgumentException("Encrypted backup requires a passphrase");
            }
            byte[] salt = readBlock(in);
            byte[] iv = readBlock(in);
            byte[] ciphertextAndTag = readBlock(in);

            SecretKey key = deriveKey(passphrase, salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv));
            try {
                return cipher.doFinal(ciphertextAndTag);
            } catch (AEADBadTagException e) {
                throw new BackupWrongPassphraseException(
                        "Incorrect passphrase, or the backup file is corrupted", e);
            }
        } catch (EOFException e) {
            throw new BackupCorruptException("Backup file is truncated", e);
        }
    }

    private static void writeBlock(DataOutputStream out, byte[] bytes) throws IOException {
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static byte[] readBlock(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > 200 * 1024 * 1024) {
            throw new BackupCorruptException("Implausible block length in backup file: " + length);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }

    private static SecretKey deriveKey(char[] passphrase, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, AES_KEY_LENGTH_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] keyBytes = factory.generateSecret(spec).getEncoded();
            try {
                return new SecretKeySpec(keyBytes, "AES");
            } finally {
                Arrays.fill(keyBytes, (byte) 0);
            }
        } finally {
            spec.clearPassword();
        }
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }
}
