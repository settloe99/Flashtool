package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class SeusRawSinInspectorTest {

    private byte[] createSin(String metadata)
            throws Exception {

        byte[] payload = {
            10, 20, 30, 40, 50, 60
        };

        byte[] certificate = metadata.getBytes(
            StandardCharsets.US_ASCII
        );

        byte[] digest = MessageDigest
            .getInstance("SHA-256")
            .digest(payload);

        int hashLength = 9 + digest.length;

        int headerLength =
            19 + hashLength + certificate.length;

        byte[] prefix = new byte[15];

        ByteBuffer header = ByteBuffer.wrap(prefix);

        header.put(0, (byte) 1);
        header.putInt(2, headerLength);
        header.putInt(11, hashLength);

        ByteBuffer image = ByteBuffer.allocate(
            headerLength + payload.length
        );

        image.put(prefix);

        image.putInt(0);
        image.putInt(payload.length);
        image.put((byte) digest.length);
        image.put(digest);

        image.putInt(certificate.length);
        image.put(certificate);

        image.put(payload);

        return image.array();
    }

    private String recognise(byte[] data)
            throws Exception {

        Path source = Files.createTempFile(
            "seus-raw-sin-", ".sin"
        );

        try {

            Files.write(source, data);

            try {

                return SeusRawSinInspector
                    .recognise(source);

            } finally {

                assertEquals(
                    Files.readAllBytes(source),
                    data,
                    "Original SIN was modified."
                );
            }

        } finally {

            Files.deleteIfExists(source);
        }
    }

    private void expectRejection(
            byte[] data,
            String message)
            throws Exception {

        try {

            recognise(data);

            fail("Invalid standalone SIN was accepted.");

        } catch (IOException expected) {

            assertTrue(
                expected.getMessage().contains(message),
                expected.getMessage()
            );
        }
    }

    @Test
    public void recognisesLoader()
            throws Exception {

        assertEquals(
            recognise(createSin("S1_Loader")),
            "loader.sin"
        );
    }

    @Test
    public void recognisesBoot()
            throws Exception {

        assertEquals(
            recognise(createSin("S1_Boot")),
            "boot.sin"
        );
    }

    @Test
    public void rejectsCorruptedPayload()
            throws Exception {

        byte[] data = createSin("S1_Loader");

        data[data.length - 1] ^= 0xFF;

        expectRejection(data, "checksum mismatch");
    }

    @Test
    public void rejectsAmbiguousType()
            throws Exception {

        expectRejection(
            createSin("S1_Loader S1_Boot"),
            "ambiguous"
        );
    }

    @Test
    public void rejectsUnknownType()
            throws Exception {

        expectRejection(
            createSin("Unknown"),
            "Unknown"
        );
    }

    @Test
    public void rejectsUnsupportedVersion()
            throws Exception {

        byte[] data = createSin("S1_Loader");

        data[0] = 2;

        expectRejection(data, "Unsupported");
    }

    @Test
    public void rejectsInvalidCertificateLength()
            throws Exception {

        byte[] data = createSin("S1_Loader");

        ByteBuffer header = ByteBuffer.wrap(data);

        int hashLength = header.getInt(11);

        header.putInt(
            15 + hashLength,
            Integer.MAX_VALUE
        );

        expectRejection(
            data,
            "Invalid SIN certificate length"
        );
    }
}