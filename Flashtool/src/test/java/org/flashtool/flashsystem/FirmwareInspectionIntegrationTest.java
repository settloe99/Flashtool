package org.flashtool.flashsystem;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class FirmwareInspectionIntegrationTest {

    private static final int PAGE = 2048;
    private static final int RECORD = 2112;

    private static byte[] createFilesystem() {

        byte[] image = new byte[RECORD * 3];

        ByteBuffer buffer = ByteBuffer.wrap(image)
            .order(ByteOrder.LITTLE_ENDIAN);

        // Root directory header.
        buffer.putInt(0, 3);
        buffer.putInt(4, 1);
        image[8] = (byte) 0xff;
        image[9] = (byte) 0xff;

        writeTags(buffer, 0, 1, 0, 65535);

        // Synthetic build.prop contents.
        byte[] properties = (
            "ro.product.model=TEST-MODEL\n"
            + "ro.product.device=TEST-MODEL\n"
            + "ro.build.version.release=2.3.4\n"
            + "ro.build.display.id=TEST-BUILD\n"
        ).getBytes(StandardCharsets.UTF_8);

        // build.prop object header.
        int header = RECORD;

        buffer.putInt(header, 1);
        buffer.putInt(header + 4, 1);

        byte[] name = "build.prop".getBytes(
            StandardCharsets.US_ASCII
        );

        System.arraycopy(
            name, 0, image, header + 10, name.length
        );

        buffer.putInt(header + 292, properties.length);

        writeTags(buffer, header, 256, 0, 65535);

        // build.prop data chunk.
        int data = RECORD * 2;

        System.arraycopy(
            properties, 0, image, data, properties.length
        );

        writeTags(
            buffer, data, 256, 1, properties.length
        );

        return image;
    }

    private static void writeTags(
            ByteBuffer buffer,
            int offset,
            int object,
            int chunk,
            int count) {

        int tags = offset + PAGE;

        buffer.putInt(tags, 4096);
        buffer.putInt(tags + 4, object);
        buffer.putInt(tags + 8, chunk);
        buffer.putInt(tags + 12, count);
    }

    private static byte[] createCertificate()
            throws IOException {

        byte[] der =
            SinCertificateInspectorTest.certificateFixture();

        ByteArrayOutputStream output =
            new ByteArrayOutputStream();

        DataOutputStream data =
            new DataOutputStream(output);

        data.writeShort(1);
        data.writeShort(der.length + 2);
        data.writeShort(der.length);
        data.write(der);

        data.writeByte(1);
        data.writeShort(128);

        // Placeholder signature. Not authenticated.
        data.write(new byte[128]);

        return output.toByteArray();
    }

    private static byte[] createSin(byte[]... blocks)
            throws Exception {

        ByteArrayOutputStream hashOutput =
            new ByteArrayOutputStream();

        DataOutputStream hashes =
            new DataOutputStream(hashOutput);

        for (byte[] block : blocks) {

            byte[] digest = MessageDigest.getInstance(
                "SHA-1"
            ).digest(block);

            hashes.writeInt(0);
            hashes.writeInt(block.length);
            hashes.writeByte(digest.length);
            hashes.write(digest);
        }

        byte[] hashTable = hashOutput.toByteArray();
        byte[] certificate = createCertificate();

        int headerLength =
            19 + hashTable.length + certificate.length;

        ByteBuffer header =
            ByteBuffer.allocate(headerLength);

        header.put(0, (byte) 1);
        header.put(6, (byte) 0x0A);
        header.putInt(2, headerLength);
        header.putInt(11, hashTable.length);

        header.position(15);
        header.put(hashTable);
        header.putInt(certificate.length);
        header.put(certificate);

        ByteArrayOutputStream image =
            new ByteArrayOutputStream();

        image.write(header.array());

        for (byte[] block : blocks) {
            image.write(block);
        }

        return image.toByteArray();
    }

    static byte[] createSystemSin()
            throws Exception {

        byte[] partition = new byte[16];

        ByteBuffer.wrap(partition)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(12, 1);

        return createSin(
            partition,
            createFilesystem()
        );
    }

    private static byte[] createKernelSin()
            throws Exception {

        return createSin(new byte[] {1, 2, 3});
    }

    private FirmwareInspectionService.InspectionResult
            inspect(Map<String, byte[]> components)
            throws Exception {

        Path archive = Files.createTempFile(
            "flashtool-integration-", ".ftf"
        );

        try {

            Manifest manifest = new Manifest();

            manifest.getMainAttributes().putValue(
                "Manifest-Version", "1.0"
            );

            manifest.getMainAttributes().putValue(
                "device", "Ne0V"
            );

            try (JarOutputStream output =
                    new JarOutputStream(
                        Files.newOutputStream(archive),
                        manifest
                    )) {

                for (var component : components.entrySet()) {

                    output.putNextEntry(
                        new JarEntry(component.getKey())
                    );

                    output.write(component.getValue());

                    output.closeEntry();
                }
            }

            byte[] original = Files.readAllBytes(archive);

            try {

                var result =
                    FirmwareInspectionService.inspect(archive);

                String expectedFingerprint =
                    java.util.HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256")
                            .digest(original)
                    );

                assertEquals(
                    result.archiveSha256(),
                    expectedFingerprint
                );

                assertTrue(result.matchesArchive(archive));

                Path changedArchive =
                    Files.createTempFile(
                        "flashtool-changed-", ".ftf"
                    );

                try {

                    byte[] changed = original.clone();

                    changed[changed.length - 1] ^= 1;

                    Files.write(changedArchive, changed);

                    assertFalse(
                        result.matchesArchive(changedArchive)
                    );

                } finally {

                    Files.deleteIfExists(changedArchive);
                }

                return result;

            } finally {

                assertTrue(
                    Arrays.equals(
                        original,
                        Files.readAllBytes(archive)
                    ),
                    "Original archive was modified."
                );
            }

        } finally {

            Files.deleteIfExists(archive);
        }
    }

    private void assertRejected(
            Map<String, byte[]> components,
            String expectedMessage) throws Exception {

        try {

            inspect(components);

            fail("Expected inspection to fail.");

        } catch (IOException ex) {

            assertTrue(
                ex.getMessage().contains(expectedMessage),
                "Unexpected error: " + ex.getMessage()
            );
        }
    }

    @Test
    public void inspectsCompleteSyntheticFirmware()
            throws Exception {

        var result = inspect(
            Map.of(
                "system.sin", createSystemSin(),
                "kernel.sin", createKernelSin(),
                "other.txt", new byte[] {1}
            )
        );

        assertEquals(result.manifestDevice(), "Ne0V");

        assertEquals(
            result.buildProperties().getModel(),
            "TEST-MODEL"
        );

        assertEquals(
            result.buildProperties().getBuildNumber(),
            "TEST-BUILD"
        );

        assertEquals(result.sinComponents().size(), 2);
        assertEquals(result.totalBlocksVerified(), 3L);

        assertEquals(
            result.totalBytesVerified(),
            16L + RECORD * 3L + 3L
        );

        assertEquals(result.uniqueCertificates(), 1L);
    }

    @Test
    public void rejectsCorruptedSecondaryComponent()
            throws Exception {

        byte[] kernel = createKernelSin();

        kernel[kernel.length - 1] ^= 1;

        assertRejected(
            Map.of(
                "system.sin", createSystemSin(),
                "kernel.sin", kernel
            ),
            "SIN checksum mismatch"
        );
    }

    @Test
    public void rejectsMalformedSecondaryCertificate()
            throws Exception {

        byte[] kernel = createKernelSin();

        int hashLength =
            ByteBuffer.wrap(kernel).getInt(11);

        int certificateStart = 19 + hashLength;

        kernel[certificateStart + 1] = 2;

        assertRejected(
            Map.of(
                "system.sin", createSystemSin(),
                "kernel.sin", kernel
            ),
            "Unsupported Sony certificate structure"
        );
    }

    @Test
    public void rejectsDuplicateComponentNames()
            throws Exception {

        assertRejected(
            Map.of(
                "system.sin", createSystemSin(),
                "kernel.sin", createKernelSin(),
                "KERNEL.SIN", createKernelSin()
            ),
            "Duplicate SIN component"
        );
    }

    @Test
    public void rejectsUnsupportedSecondarySinVersion()
            throws Exception {

        byte[] kernel = createKernelSin();

        kernel[0] = 2;

        assertRejected(
            Map.of(
                "system.sin", createSystemSin(),
                "kernel.sin", kernel
            ),
            "Unsupported SIN certificate format"
        );
    }
}