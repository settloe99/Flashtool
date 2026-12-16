package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class LegacySinInspectionGuardTest {

    private static final int BLOCK_SIZE = 2112;

    private static final int HASH_TABLE_SIZE = 58;

    private static final int CERTIFICATE_SIZE = 4;

    private static final int HEADER_SIZE =
        19 + HASH_TABLE_SIZE + CERTIFICATE_SIZE;

    private static final int CERTIFICATE_LENGTH_OFFSET =
        15 + HASH_TABLE_SIZE;

    private static final int SECOND_BLOCK_OFFSET = 44;

    private byte[] createSin() {

        ByteBuffer buffer = ByteBuffer.allocate(
            HEADER_SIZE + 16 + BLOCK_SIZE
        );

        // SIN v1 header.
        buffer.put(0, (byte) 1);
        buffer.putInt(2, HEADER_SIZE);
        buffer.put(6, (byte) 0x0A);
        buffer.putInt(11, HASH_TABLE_SIZE);

        buffer.position(15);

        // Partition information block.
        buffer.putInt(0);
        buffer.putInt(16);
        buffer.put((byte) 20);
        buffer.put(new byte[20]);

        // Filesystem data block.
        buffer.putInt(0);
        buffer.putInt(BLOCK_SIZE);
        buffer.put((byte) 20);
        buffer.put(new byte[20]);

        // Synthetic certificate data.
        buffer.putInt(CERTIFICATE_SIZE);
        buffer.put(new byte[CERTIFICATE_SIZE]);

        // Little-endian partition information.
        buffer.order(ByteOrder.LITTLE_ENDIAN);

        buffer.putInt(HEADER_SIZE + 12, 2);

        return buffer.array();
    }

    private long validate(byte[] image)
            throws IOException {

        Path path = Files.createTempFile(
            "flashtool-sin-guard-test-", ".sin"
        );

        try {

            Files.write(path, image);

            return LegacySinInspectionGuard.validate(path);

        } finally {

            Files.deleteIfExists(path);
        }
    }

    @Test
    public void acceptsValidStructure()
            throws Exception {

        assertEquals(
            validate(createSin()),
            4224L
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsupportedVersion()
            throws Exception {

        byte[] image = createSin();

        image[0] = 2;

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsupportedPayloadType()
            throws Exception {

        byte[] image = createSin();

        image[6] = 0;

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTruncatedHeader()
            throws Exception {

        validate(new byte[10]);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsOversizedHeader()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image).putInt(
            2, Integer.MAX_VALUE
        );

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidHashTableLength()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image).putInt(11, -1);

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsNegativeBlockOffset()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image).putInt(
            SECOND_BLOCK_OFFSET, -1
        );

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsOversizedBlock()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image).putInt(
            SECOND_BLOCK_OFFSET + 4,
            Integer.MAX_VALUE
        );

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsupportedDigestLength()
            throws Exception {

        byte[] image = createSin();

        image[SECOND_BLOCK_OFFSET + 8] = 16;

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidCertificateLength()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image).putInt(
            CERTIFICATE_LENGTH_OFFSET,
            Integer.MAX_VALUE
        );

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsCertificateBoundaryMismatch()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image).putInt(
            CERTIFICATE_LENGTH_OFFSET,
            CERTIFICATE_SIZE - 1
        );

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTruncatedPayload()
            throws Exception {

        byte[] image = createSin();

        validate(
            Arrays.copyOf(image, image.length - 1)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnaccountedPayload()
            throws Exception {

        byte[] image = createSin();

        validate(
            Arrays.copyOf(image, image.length + 1)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidPartitionSize()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(HEADER_SIZE + 12, 0);

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsExcessiveOutputSize()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(
                HEADER_SIZE + 12,
                Integer.MAX_VALUE
            );

        validate(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsBlockOutsideOutputImage()
            throws Exception {

        byte[] image = createSin();

        ByteBuffer.wrap(image).putInt(
            SECOND_BLOCK_OFFSET, 10000
        );

        validate(image);
    }
}