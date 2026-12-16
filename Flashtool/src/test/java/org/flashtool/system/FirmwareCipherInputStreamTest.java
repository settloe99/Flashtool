package org.flashtool.system;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.Security;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.testng.annotations.Test;

import com.google.common.hash.Hashing;
import com.google.common.io.BaseEncoding;

import static org.testng.Assert.*;

public class FirmwareCipherInputStreamTest {

    private static final byte[] PAYLOAD = {
        10, 20, 30, 40, 50, 60
    };

    private static class TrackingInputStream
            extends ByteArrayInputStream {

        private boolean closed;

        TrackingInputStream(byte[] data) {
            super(data);
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private byte[] encryptAES() throws Exception {

        if (Security.getProvider("BC") == null) {
            Security.addProvider(
                new BouncyCastleProvider()
            );
        }

        SecretKeySpec key = new SecretKeySpec(
            Hashing.sha256().hashBytes(
                OS.AESKey.getBytes(
                    StandardCharsets.UTF_8
                )
            ).asBytes(),
            "AES"
        );

        IvParameterSpec iv = new IvParameterSpec(
            BaseEncoding.base16().decode(OS.AESIV)
        );

        Cipher cipher = Cipher.getInstance(
            "AES/CTR/NoPadding", "BC"
        );

        cipher.init(Cipher.ENCRYPT_MODE, key, iv);

        return cipher.doFinal(PAYLOAD);
    }

    private byte[] encryptRC4() throws Exception {

        if (Security.getProvider("BC") == null) {
            Security.addProvider(
                new BouncyCastleProvider()
            );
        }

        SecretKeySpec key = new SecretKeySpec(
            BaseEncoding.base64().decode(OS.RC4Key),
            "RC4"
        );

        Cipher cipher = Cipher.getInstance("RC4");

        cipher.init(Cipher.ENCRYPT_MODE, key);

        return cipher.doFinal(PAYLOAD);
    }

    private void verifyStream(
            InputStream decoded,
            TrackingInputStream source)
            throws Exception {

        try (InputStream input = decoded) {

            assertEquals(input.read(), 10);

            byte[] buffer = {
                99, 99, 99, 99, 99
            };

            assertEquals(
                input.read(buffer, 2, 1),
                1
            );

            assertEquals(
                buffer,
                new byte[] {99, 99, 20, 99, 99}
            );

            assertEquals(
                input.readAllBytes(),
                new byte[] {30, 40, 50, 60}
            );

            assertEquals(input.read(), -1);
        }

        assertTrue(
            source.closed,
            "Underlying input stream was not closed."
        );
    }

    @Test
    public void aesSupportsBulkReadsAndClosesSource()
            throws Exception {

        TrackingInputStream source =
            new TrackingInputStream(encryptAES());

        verifyStream(
            new AESInputStream(source),
            source
        );
    }

    @Test
    public void rc4SupportsBulkReadsAndClosesSource()
            throws Exception {

        TrackingInputStream source =
            new TrackingInputStream(encryptRC4());

        verifyStream(
            new RC4InputStream(source),
            source
        );
    }

    @Test
    public void aesClosesSourceBeforeEndOfFile()
            throws Exception {

        TrackingInputStream source =
            new TrackingInputStream(encryptAES());

        try (var input = new AESInputStream(source)) {
            assertEquals(input.read(), 10);
        }

        assertTrue(source.closed);
    }

    @Test
    public void rc4ClosesSourceBeforeEndOfFile()
            throws Exception {

        TrackingInputStream source =
            new TrackingInputStream(encryptRC4());

        try (var input = new RC4InputStream(source)) {
            assertEquals(input.read(), 10);
        }

        assertTrue(source.closed);
    }
}