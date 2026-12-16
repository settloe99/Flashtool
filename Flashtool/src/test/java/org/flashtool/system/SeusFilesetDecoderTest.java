package org.flashtool.system;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Security;
import java.util.Arrays;
import java.util.Comparator;
import java.util.zip.GZIPOutputStream;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.testng.annotations.Test;

import com.google.common.hash.Hashing;
import com.google.common.io.BaseEncoding;

import static org.testng.Assert.*;

public class SeusFilesetDecoderTest {

    private static final byte[] PAYLOAD = {
        10, 20, 30, 40, 50, 60
    };

    @FunctionalInterface
    private interface TestAction {

        void run(Path source, Path destination)
            throws Exception;
    }

    private void withFiles(
            byte[] content,
            TestAction action)
            throws Exception {

        Path directory = Files.createTempDirectory(
            "seus-decoder-test-"
        );

        Path source = directory.resolve("FILESET");

        Path destination =
            directory.resolve("decoded");

        try {

            Files.write(source, content);

            action.run(source, destination);

            assertEquals(
                Files.readAllBytes(source),
                content,
                "Original fileset was modified."
            );

        } finally {

            try (var paths = Files.walk(directory)) {

                for (Path path : paths.sorted(
                        Comparator.reverseOrder()
                    ).toList()) {

                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private byte[] gzip(byte[] data)
            throws IOException {

        ByteArrayOutputStream output =
            new ByteArrayOutputStream();

        try (GZIPOutputStream gzip =
                new GZIPOutputStream(output)) {

            gzip.write(data);
        }

        return output.toByteArray();
    }

    private void ensureProvider() {

        if (Security.getProvider("BC") == null) {

            Security.addProvider(
                new BouncyCastleProvider()
            );
        }
    }

    private byte[] encryptAES(byte[] data)
            throws Exception {

        ensureProvider();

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

        return cipher.doFinal(data);
    }

    private byte[] encryptRC4(byte[] data)
            throws Exception {

        ensureProvider();

        SecretKeySpec key = new SecretKeySpec(
            BaseEncoding.base64().decode(OS.RC4Key),
            "RC4"
        );

        Cipher cipher = Cipher.getInstance("RC4");

        cipher.init(Cipher.ENCRYPT_MODE, key);

        return cipher.doFinal(data);
    }

    private void verifyDecoding(
            byte[] encoded,
            SeusFilesetDecoder.Format expected)
            throws Exception {

        withFiles(encoded, (source, destination) -> {

            assertEquals(
                SeusFilesetDecoder.decode(
                    source,
                    destination,
                    PAYLOAD.length
                ),
                expected
            );

            assertEquals(
                Files.readAllBytes(destination),
                PAYLOAD
            );
        });
    }

    private void expectRejection(
            Path source,
            Path destination,
            long limit)
            throws Exception {

        try {

            SeusFilesetDecoder.decode(
                source,
                destination,
                limit
            );

            fail("Expected fileset rejection.");

        } catch (IOException expected) {
            // Expected rejection.
        }
    }

    @Test
    public void decodesGzip() throws Exception {

        verifyDecoding(
            gzip(PAYLOAD),
            SeusFilesetDecoder.Format.GZIP
        );
    }

    @Test
    public void decodesAesGzip() throws Exception {

        verifyDecoding(
            encryptAES(gzip(PAYLOAD)),
            SeusFilesetDecoder.Format.AES_GZIP
        );
    }

    @Test
    public void decodesRc4Gzip() throws Exception {

        verifyDecoding(
            encryptRC4(gzip(PAYLOAD)),
            SeusFilesetDecoder.Format.RC4_GZIP
        );
    }

    @Test
    public void preservesRawData() throws Exception {

        verifyDecoding(
            PAYLOAD,
            SeusFilesetDecoder.Format.RAW
        );
    }

    @Test
    public void rejectsTruncatedGzip()
            throws Exception {

        byte[] compressed = gzip(PAYLOAD);

        byte[] truncated = Arrays.copyOf(
            compressed,
            compressed.length - 4
        );

        withFiles(truncated, (source, destination) -> {

            expectRejection(source, destination, 100);

            assertFalse(Files.exists(destination));
        });
    }

    @Test
    public void rejectsOversizedDecompression()
            throws Exception {

        withFiles(
            gzip(new byte[1024]),
            (source, destination) -> {

                expectRejection(
                    source, destination, 512
                );

                assertFalse(Files.exists(destination));
            }
        );
    }

    @Test
    public void rejectsOversizedRawData()
            throws Exception {

        withFiles(PAYLOAD, (source, destination) -> {

            expectRejection(source, destination, 3);

            assertFalse(Files.exists(destination));
        });
    }

    @Test
    public void preservesExistingDestination()
            throws Exception {

        withFiles(
            gzip(PAYLOAD),
            (source, destination) -> {

                byte[] existing = {99, 98, 97};

                Files.write(destination, existing);

                expectRejection(
                    source, destination, 100
                );

                assertEquals(
                    Files.readAllBytes(destination),
                    existing
                );
            }
        );
    }

    @Test
    public void rejectsEmptyFileset()
            throws Exception {

        withFiles(
            gzip(new byte[0]),
            (source, destination) -> {

                expectRejection(
                    source, destination, 100
                );

                assertFalse(Files.exists(destination));
            }
        );
    }

    @Test
    public void rejectsExhaustedBudget()
            throws Exception {

        withFiles(PAYLOAD, (source, destination) -> {

            expectRejection(source, destination, 0);

            assertFalse(Files.exists(destination));
        });
    }
}