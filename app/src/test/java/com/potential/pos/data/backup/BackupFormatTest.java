package com.potential.pos.data.backup;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * The binary envelope on its own — no Room, no Context, no Robolectric needed, since
 * {@link BackupFormat} touches nothing but the JDK. See {@code BackupRepositoryTest} for the
 * full database round trip.
 */
public class BackupFormatTest {

    private static final byte[] PAYLOAD = "the quick brown fox".getBytes(StandardCharsets.UTF_8);

    private static BackupHeader header(boolean encrypted) {
        return new BackupHeader(BackupFormat.FORMAT_VERSION, encrypted, "0.1.0", 1, 5,
                1_700_000_000_000L);
    }

    @Test
    public void roundTrip_unencrypted_payloadMatches() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupFormat.write(out, header(false), PAYLOAD, null);

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        BackupHeader readHeader = BackupFormat.readHeader(in);
        byte[] readPayload = BackupFormat.readPayload(in, readHeader, null);

        assertFalse(readHeader.encrypted);
        assertEquals(5, readHeader.schemaVersion);
        assertEquals("0.1.0", readHeader.appVersionName);
        assertArrayEquals(PAYLOAD, readPayload);
    }

    @Test
    public void roundTrip_encrypted_correctPassphrase_payloadMatches() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        char[] passphrase = "correct horse battery staple".toCharArray();
        BackupFormat.write(out, header(true), PAYLOAD, passphrase);

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        BackupHeader readHeader = BackupFormat.readHeader(in);
        byte[] readPayload = BackupFormat.readPayload(in, readHeader, "correct horse battery staple".toCharArray());

        assertTrue(readHeader.encrypted);
        assertArrayEquals(PAYLOAD, readPayload);
    }

    @Test
    public void header_readableWithoutPassphrase_evenWhenPayloadIsEncrypted() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupFormat.write(out, header(true), PAYLOAD, "some passphrase".toCharArray());

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        BackupHeader readHeader = BackupFormat.readHeader(in);

        assertTrue(readHeader.encrypted);
        assertEquals(5, readHeader.schemaVersion);
        assertEquals(1_700_000_000_000L, readHeader.createdAtEpochMillis);
        // No passphrase was supplied above and readHeader never asked for one.
    }

    @Test
    public void wrongPassphrase_failsCleanly_notACrash() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupFormat.write(out, header(true), PAYLOAD, "the real passphrase".toCharArray());

        ByteArrayInputStream in = new ByteArrayInputStream(out.toByteArray());
        BackupHeader readHeader = BackupFormat.readHeader(in);

        BackupWrongPassphraseException thrown = assertThrows(BackupWrongPassphraseException.class,
                () -> BackupFormat.readPayload(in, readHeader, "the wrong passphrase".toCharArray()));
        assertTrue(thrown.getMessage().toLowerCase().contains("passphrase"));
    }

    @Test
    public void corruptedFile_badMagic_rejectedWithoutCrashing() {
        byte[] garbage = "this is not a backup file at all, just some bytes".getBytes(StandardCharsets.UTF_8);

        assertThrows(BackupCorruptException.class,
                () -> BackupFormat.readHeader(new ByteArrayInputStream(garbage)));
    }

    @Test
    public void truncatedFile_rejectedWithoutCrashing() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupFormat.write(out, header(false), PAYLOAD, null);
        byte[] full = out.toByteArray();

        // Cut it off partway through the header - truncated before even that much is readable.
        byte[] truncatedHeader = Arrays.copyOf(full, 5);
        assertThrows(BackupCorruptException.class,
                () -> BackupFormat.readHeader(new ByteArrayInputStream(truncatedHeader)));

        // Cut it off partway through the payload - header reads fine, payload does not.
        byte[] truncatedPayload = Arrays.copyOf(full, full.length - 5);
        ByteArrayInputStream in = new ByteArrayInputStream(truncatedPayload);
        BackupHeader readHeader = BackupFormat.readHeader(in);
        assertThrows(BackupCorruptException.class,
                () -> BackupFormat.readPayload(in, readHeader, null));
    }

    @Test
    public void newerFormatVersion_rejected() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupFormat.write(out, header(false), PAYLOAD, null);
        byte[] bytes = out.toByteArray();
        // Byte 4 (after the 4-byte magic) is the format version.
        bytes[4] = (byte) (BackupFormat.FORMAT_VERSION + 1);

        BackupCorruptException thrown = assertThrows(BackupCorruptException.class,
                () -> BackupFormat.readHeader(new ByteArrayInputStream(bytes)));
        assertTrue(thrown.getMessage().toLowerCase().contains("newer"));
    }
}
