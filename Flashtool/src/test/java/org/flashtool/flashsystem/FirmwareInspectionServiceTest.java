package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class FirmwareInspectionServiceTest {

    private void assertRejected(
            String device,
            Map<String, byte[]> entries,
            String expectedMessage) throws Exception {

        Path archive = Files.createTempFile(
            "flashtool-inspection-test-", ".ftf"
        );

        try {

            Manifest manifest = new Manifest();

            manifest.getMainAttributes().putValue(
                "Manifest-Version", "1.0"
            );

            if (device != null) {

                manifest.getMainAttributes().putValue(
                    "device", device
                );
            }

            try (JarOutputStream output =
                    new JarOutputStream(
                        Files.newOutputStream(archive),
                        manifest
                    )) {

                for (var entry : entries.entrySet()) {

                    output.putNextEntry(
                        new JarEntry(entry.getKey())
                    );

                    output.write(entry.getValue());

                    output.closeEntry();
                }
            }

            byte[] original = Files.readAllBytes(archive);

            try {

                FirmwareInspectionService.inspect(archive);

                fail("Expected firmware inspection to fail.");

            } catch (IOException e) {

                assertTrue(
                    e.getMessage().contains(expectedMessage),
                    "Unexpected error: " + e.getMessage()
                );
            }

            assertTrue(
                Arrays.equals(
                    original,
                    Files.readAllBytes(archive)
                ),
                "Original archive was modified."
            );

        } finally {

            Files.deleteIfExists(archive);
        }
    }

    @Test
    public void rejectsMissingDeviceIdentifier()
            throws Exception {

        assertRejected(
            null,
            Map.of("system.sin", new byte[32]),
            "Missing firmware manifest device identifier"
        );
    }

    @Test
    public void rejectsMissingSystemImage()
            throws Exception {

        assertRejected(
            "TEST-MODEL",
            Map.of("other.sin", new byte[32]),
            "Expected exactly one system.sin entry"
        );
    }

    @Test
    public void rejectsAmbiguousSystemImages()
            throws Exception {

        assertRejected(
            "TEST-MODEL",
            Map.of(
                "system.sin", new byte[32],
                "SYSTEM.SIN", new byte[32]
            ),
            "Expected exactly one system.sin entry"
        );
    }

    @Test
    public void rejectsEmptySystemImage()
            throws Exception {

        assertRejected(
            "TEST-MODEL",
            Map.of("system.sin", new byte[0]),
            "Invalid system.sin entry size"
        );
    }

    @Test
    public void rejectsUnsupportedSinVersion()
            throws Exception {

        assertRejected(
            "TEST-MODEL",
            Map.of("system.sin", new byte[32]),
            "Only legacy SIN version 1 is supported"
        );
    }
}