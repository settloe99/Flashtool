package org.flashtool.flashsystem;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class SinIntegrityInspectorTest {

    private byte[] createSin(String... algorithms)
            throws Exception {

        ByteArrayOutputStream hashes =
            new ByteArrayOutputStream();

        DataOutputStream descriptors =
            new DataOutputStream(hashes);

        ByteArrayOutputStream payload =
            new ByteArrayOutputStream();

        int offset = 0;

        for (int i = 0; i < algorithms.length; i++) {

            byte[] data = (
                "Flashtool integrity test block " + i
            ).getBytes(StandardCharsets.UTF_8);

            byte[] digest = MessageDigest.getInstance(
                algorithms[i]
            ).digest(data);

            descriptors.writeInt(offset);
            descriptors.writeInt(data.length);
            descriptors.writeByte(digest.length);
            descriptors.write(digest);

            payload.write(data);

            offset += data.length;
        }

        byte[] hashTable = hashes.toByteArray();

        int headerLength = 19 + hashTable.length;

        ByteBuffer header =
            ByteBuffer.allocate(headerLength);

        header.put(0, (byte) 1);
        header.putInt(2, headerLength);
        header.putInt(11, hashTable.length);

        header.position(15);
        header.put(hashTable);

        // No certificate is needed for integrity tests.
        header.putInt(0);

        ByteArrayOutputStream image =
            new ByteArrayOutputStream();

        image.write(header.array());
        image.write(payload.toByteArray());

        return image.toByteArray();
    }

    private SinIntegrityInspector.IntegrityResult inspect(
            byte[] image) throws IOException {

        return SinIntegrityInspector.inspect(
            new ByteArrayInputStream(image),
            image.length
        );
    }

    @Test
    public void verifiesSha1Block() throws Exception {

        var result = inspect(createSin("SHA-1"));

        assertEquals(result.blocksVerified(), 1);
        assertEquals(result.sha1Blocks(), 1);
        assertEquals(result.sha256Blocks(), 0);
        assertTrue(result.bytesVerified() > 0);
    }

    @Test
    public void verifiesSha256Block() throws Exception {

        var result = inspect(createSin("SHA-256"));

        assertEquals(result.blocksVerified(), 1);
        assertEquals(result.sha256Blocks(), 1);
    }

    @Test
    public void verifiesMixedBlocks() throws Exception {

        var result = inspect(
            createSin("SHA-1", "SHA-256", "SHA-1")
        );

        assertEquals(result.blocksVerified(), 3);
        assertEquals(result.sha1Blocks(), 2);
        assertEquals(result.sha256Blocks(), 1);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsModifiedPayload() throws Exception {

        byte[] image = createSin("SHA-1");

        image[image.length - 1] ^= 1;

        inspect(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTruncatedPayload() throws Exception {

        byte[] image = createSin("SHA-256");

        inspect(
            Arrays.copyOf(image, image.length - 1)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTrailingPayload() throws Exception {

        byte[] image = createSin("SHA-1");

        inspect(
            Arrays.copyOf(image, image.length + 1)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsupportedVersion() throws Exception {

        byte[] image = createSin("SHA-1");

        image[0] = 2;

        inspect(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsOversizedBlock() throws Exception {

        byte[] image = createSin("SHA-1");

        ByteBuffer.wrap(image).putInt(
            19, Integer.MAX_VALUE
        );

        inspect(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsupportedDigest() throws Exception {

        byte[] image = createSin("SHA-1");

        image[23] = 16;

        inspect(image);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsMissingHashTable() throws Exception {

        byte[] image = createSin("SHA-1");

        ByteBuffer.wrap(image).putInt(11, 0);

        inspect(image);
    }
}