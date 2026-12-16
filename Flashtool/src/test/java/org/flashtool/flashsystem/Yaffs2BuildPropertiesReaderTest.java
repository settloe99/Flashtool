package org.flashtool.flashsystem;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class Yaffs2BuildPropertiesReaderTest {

    private static final int PAGE = 2048;
    private static final int RECORD = 2112;
    private static final int OBJECT_ID = 256;

    private byte[] header(String name, int size) {

        byte[] record = new byte[RECORD];

        ByteBuffer buffer = ByteBuffer.wrap(record)
            .order(ByteOrder.LITTLE_ENDIAN);

        buffer.putInt(0, 1);
        buffer.putInt(4, 1);

        byte[] filename =
            name.getBytes(StandardCharsets.US_ASCII);

        System.arraycopy(
            filename, 0, record, 10, filename.length
        );

        buffer.putInt(292, size);

        buffer.putInt(PAGE, 4096);
        buffer.putInt(PAGE + 4, OBJECT_ID);
        buffer.putInt(PAGE + 8, 0);
        buffer.putInt(PAGE + 12, 65535);

        return record;
    }

    private byte[] chunk(int number, byte[] content) {

        byte[] record = new byte[RECORD];

        Arrays.fill(record, (byte) 0xff);

        System.arraycopy(
            content, 0, record, 0, content.length
        );

        ByteBuffer buffer = ByteBuffer.wrap(record)
            .order(ByteOrder.LITTLE_ENDIAN);

        buffer.putInt(PAGE, 4096);
        buffer.putInt(PAGE + 4, OBJECT_ID);
        buffer.putInt(PAGE + 8, number);
        buffer.putInt(PAGE + 12, content.length);

        return record;
    }

    private FirmwareBuildProperties read(byte[]... records)
            throws Exception {

        Path image = Files.createTempFile(
            "flashtool-yaffs-test-", ".yaffs2"
        );

        try {

            ByteArrayOutputStream output =
                new ByteArrayOutputStream();

            for (byte[] record : records) {
                output.write(record);
            }

            Files.write(image, output.toByteArray());

            return Yaffs2BuildPropertiesReader.read(image);

        } finally {

            Files.deleteIfExists(image);
        }
    }

    @Test
    public void readsSingleChunkProperties() throws Exception {

        byte[] content = (
            "ro.product.model=TEST-MODEL\n"
            + "ro.build.display.id=TEST-BUILD\n"
        ).getBytes(StandardCharsets.UTF_8);

        FirmwareBuildProperties properties = read(
            header("build.prop", content.length),
            chunk(1, content)
        );

        assertEquals(properties.getModel(), "TEST-MODEL");

        assertEquals(
            properties.getBuildNumber(), "TEST-BUILD"
        );
    }

    @Test
    public void readsMultipleChunks() throws Exception {

        byte[] content = (
            "#" + "x".repeat(2500) + "\n"
            + "ro.product.model=TEST-MODEL\n"
        ).getBytes(StandardCharsets.UTF_8);

        FirmwareBuildProperties properties = read(
            header("build.prop", content.length),
            chunk(1, Arrays.copyOfRange(content, 0, PAGE)),
            chunk(2, Arrays.copyOfRange(
                content, PAGE, content.length
            ))
        );

        assertEquals(properties.getModel(), "TEST-MODEL");
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsMissingProperties() throws Exception {

        read(header("other.txt", 100));
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsDuplicateHeaders() throws Exception {

        read(
            header("build.prop", 100),
            header("build.prop", 100)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsDuplicateChunks() throws Exception {

        byte[] content = "test".getBytes(
            StandardCharsets.UTF_8
        );

        read(
            header("build.prop", content.length),
            chunk(1, content),
            chunk(1, content)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsIncompleteFile() throws Exception {

        read(
            header("build.prop", 3000),
            chunk(1, new byte[PAGE])
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsOversizedProperties() throws Exception {

        read(header("build.prop", 256 * 1024 + 1));
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsupportedImageLayout() throws Exception {

        read(new byte[100]);
    }
}