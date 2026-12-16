package org.flashtool.flashsystem;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class BundlePreparationSecurityTest {

    private Path createArchive(
            Map<String, byte[]> entries)
            throws Exception {

        Path archive = Files.createTempFile(
            "flashtool-bundle-test-", ".ftf"
        );

        Manifest manifest = new Manifest();

        var attributes = manifest.getMainAttributes();

        attributes.putValue("Manifest-Version", "1.0");
        attributes.putValue("device", "MT11i");
        attributes.putValue("version", "TEST");
        attributes.putValue("branding", "Synthetic");
        attributes.putValue("noerase", "");

        try {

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

            return archive;

        } catch (Exception ex) {

            Files.deleteIfExists(archive);

            throw ex;
        }
    }

    private BundleEntry findEntry(
            Bundle bundle, String name) {

        var entries = bundle.allEntries();

        while (entries.hasMoreElements()) {

            BundleEntry entry =
                entries.nextElement();

            if (name.equals(entry.getName())) {
                return entry;
            }
        }

        throw new AssertionError(
            "Bundle entry not found: " + name
        );
    }

    @Test
    public void preparesAndCleansValidBundle()
            throws Exception {

        byte[] system =
            FirmwareInspectionIntegrationTest
                .createSystemSin();

        Path archive = createArchive(
            Map.of("system.sin", system)
        );

        byte[] original = Files.readAllBytes(archive);

        try {

            Bundle bundle = new Bundle(
                archive.toString(),
                Bundle.JARTYPE
            );

            try {

                assertTrue(bundle.open());

                BundleEntry entry = findEntry(
                    bundle, "system.sin"
                );

                Path extracted = Path.of(
                    entry.getAbsolutePath()
                );

                Path workspace = extracted.getParent();

                assertTrue(
                    workspace.getFileName().toString()
                        .startsWith("flashtool-prepared-")
                );

                assertEquals(
                    Files.readAllBytes(extracted),
                    system
                );

                bundle.close();

                assertFalse(Files.exists(extracted));
                assertFalse(Files.exists(workspace));

                assertEquals(
                    Files.readAllBytes(archive),
                    original
                );

            } finally {

                bundle.close();
            }

        } finally {

            Files.deleteIfExists(archive);
        }
    }

    @Test
    public void rejectsUnsafeUnselectedArchiveEntry()
            throws Exception {

        Path archive = createArchive(
            Map.of(
                "system.sin",
                FirmwareInspectionIntegrationTest
                    .createSystemSin(),

                "../outside.txt",
                new byte[] {1, 2, 3}
            )
        );

        byte[] original = Files.readAllBytes(archive);

        try {

            Bundle bundle = new Bundle(
                archive.toString(),
                Bundle.JARTYPE
            );

            try {

                assertFalse(bundle.open());

            } finally {

                bundle.close();
            }

            assertEquals(
                Files.readAllBytes(archive),
                original
            );

        } finally {

            Files.deleteIfExists(archive);
        }
    }

    @Test
    public void rejectsConvertedFilenameCollision()
            throws Exception {

        byte[] system =
            FirmwareInspectionIntegrationTest
                .createSystemSin();

        Path archive = createArchive(
            Map.of(
                "system.sin", system,
                "system.sinb", system
            )
        );

        try {

            Bundle bundle = new Bundle(
                archive.toString(),
                Bundle.JARTYPE
            );

            try {

                assertFalse(bundle.open());

            } finally {

                bundle.close();
            }

        } finally {

            Files.deleteIfExists(archive);
        }
    }

    @Test
    public void isolatesConcurrentPreparedBundles()
            throws Exception {

        byte[] system =
            FirmwareInspectionIntegrationTest
                .createSystemSin();

        Path archive = createArchive(
            Map.of("system.sin", system)
        );

        try {

            Bundle first = new Bundle(
                archive.toString(),
                Bundle.JARTYPE
            );

            Bundle second = null;

            try {

                second = new Bundle(
                    archive.toString(),
                    Bundle.JARTYPE
                );

                assertTrue(first.open());
                assertTrue(second.open());

                Path firstFile = Path.of(
                    findEntry(first, "system.sin")
                        .getAbsolutePath()
                );

                Path secondFile = Path.of(
                    findEntry(second, "system.sin")
                        .getAbsolutePath()
                );

                assertNotEquals(
                    firstFile.getParent(),
                    secondFile.getParent()
                );

                first.close();

                assertFalse(Files.exists(firstFile));

                assertTrue(Files.exists(secondFile));

                assertEquals(
                    Files.readAllBytes(secondFile),
                    system
                );

            } finally {

                try {

                    first.close();

                } finally {

                    if (second != null) {
                        second.close();
                    }
                }
            }

        } finally {

            Files.deleteIfExists(archive);
        }
    }
}