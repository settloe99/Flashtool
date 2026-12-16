package org.flashtool.flashsystem;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.testng.SkipException;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class FirmwarePreparationWorkspaceTest {

    @FunctionalInterface
    private interface ArchiveAction {

        void run(JarFile archive) throws Exception;
    }

    @FunctionalInterface
    private interface CheckedAction {

        void run() throws Exception;
    }

    private void withArchive(
            Map<String, byte[]> entries,
            ArchiveAction action)
            throws Exception {

        Path file = Files.createTempFile(
            "flashtool-workspace-test-", ".ftf"
        );

        try {

            try (ZipOutputStream output =
                    new ZipOutputStream(
                        Files.newOutputStream(file)
                    )) {

                for (var entry : entries.entrySet()) {

                    output.putNextEntry(
                        new ZipEntry(entry.getKey())
                    );

                    output.write(entry.getValue());

                    output.closeEntry();
                }
            }

            byte[] original = Files.readAllBytes(file);

            try (JarFile archive =
                    new JarFile(file.toFile())) {

                action.run(archive);

            } finally {

                assertEquals(
                    Files.readAllBytes(file),
                    original,
                    "Original firmware archive changed."
                );
            }

        } finally {

            Files.deleteIfExists(file);
        }
    }

    private void expectFailure(CheckedAction action)
            throws Exception {

        try {

            action.run();

            fail("Expected an IOException.");

        } catch (IOException expected) {
            // Expected rejection.
        }
    }

    @Test
    public void extractsValidFirmware()
            throws Exception {

        byte[] content = {1, 2, 3, 4};

        withArchive(
            Map.of("system.sin", content),
            archive -> {

                Path directory;

                try (var workspace =
                        FirmwarePreparationWorkspace
                            .create(archive)) {

                    directory = workspace.directory();

                    Path extracted =
                        workspace.extract("system.sin");

                    assertEquals(
                        Files.readAllBytes(extracted),
                        content
                    );

                    assertTrue(
                        extracted.startsWith(directory)
                    );
                }

                assertFalse(Files.exists(directory));
            }
        );
    }

    @Test
    public void extractsNestedConvertedFilename()
            throws Exception {

        withArchive(
            Map.of(
                "boot/loader.sinb",
                new byte[] {1, 2}
            ),
            archive -> {

                try (var workspace =
                        FirmwarePreparationWorkspace
                            .create(archive)) {

                    Path extracted = workspace.extract(
                        "boot/loader.sinb"
                    );

                    assertEquals(
                        extracted,
                        workspace.directory()
                            .resolve("boot/loader.sin")
                    );

                    assertEquals(
                        Files.readAllBytes(extracted),
                        new byte[] {1, 2}
                    );
                }
            }
        );
    }

    @Test
    public void rejectsUnsafeUnselectedEntry()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1},
                "../outside.sin", new byte[] {2}
            ),
            archive -> {

                expectFailure(() -> {

                    try (var workspace =
                            FirmwarePreparationWorkspace
                                .create(archive)) {
                    }
                });
            }
        );
    }

    @Test
    public void rejectsConflictingArchiveDestinations()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1},
                "system.sinb", new byte[] {2}
            ),
            archive -> {

                expectFailure(() -> {

                    try (var workspace =
                            FirmwarePreparationWorkspace
                                .create(archive)) {
                    }
                });
            }
        );
    }

    @Test
    public void rejectsExcessiveEntrySize()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin",
                new byte[] {1, 2, 3, 4}
            ),
            archive -> {

                expectFailure(() -> {

                    try (var workspace =
                            FirmwarePreparationWorkspace
                                .create(archive, 3, 100)) {
                    }
                });
            }
        );
    }

    @Test
    public void rejectsExcessiveCombinedSize()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1, 2, 3},
                "kernel.sin", new byte[] {4, 5, 6}
            ),
            archive -> {

                expectFailure(() -> {

                    try (var workspace =
                            FirmwarePreparationWorkspace
                                .create(archive, 10, 5)) {
                    }
                });
            }
        );
    }

    @Test
    public void repeatedExtractionUsesExistingFile()
            throws Exception {

        withArchive(
            Map.of("loader.sin", new byte[] {1}),
            archive -> {

                try (var workspace =
                        FirmwarePreparationWorkspace
                            .create(archive)) {

                    Path first =
                        workspace.extract("loader.sin");

                    Path second =
                        workspace.extract("loader.sin");

                    assertEquals(first, second);

                    assertEquals(
                        Files.readAllBytes(second),
                        new byte[] {1}
                    );
                }
            }
        );
    }

    @Test
    public void independentWorkspacesDoNotInterfere()
            throws Exception {

        withArchive(
            Map.of("system.sin", new byte[] {1}),
            archive -> {

                try (
                    var first =
                        FirmwarePreparationWorkspace
                            .create(archive);

                    var second =
                        FirmwarePreparationWorkspace
                            .create(archive)
                ) {

                    assertNotEquals(
                        first.directory(),
                        second.directory()
                    );

                    Path firstFile =
                        first.extract("system.sin");

                    Path secondFile =
                        second.extract("system.sin");

                    first.close();

                    assertFalse(Files.exists(firstFile));

                    assertTrue(Files.exists(secondFile));
                }
            }
        );
    }

    @Test
    public void failureRemovesPartiallyPreparedFiles()
            throws Exception {

        withArchive(
            Map.of("system.sin", new byte[] {1}),
            archive -> {

                try (var workspace =
                        FirmwarePreparationWorkspace
                            .create(archive)) {

                    Path directory = workspace.directory();

                    workspace.extract("system.sin");

                    expectFailure(
                        () -> workspace.extract(
                            "missing.sin"
                        )
                    );

                    assertFalse(Files.exists(directory));

                    expectFailure(
                        () -> workspace.extract(
                            "system.sin"
                        )
                    );
                }
            }
        );
    }

    @Test
    public void rejectsExistingDestination()
            throws Exception {

        withArchive(
            Map.of("system.sin", new byte[] {1}),
            archive -> {

                try (var workspace =
                        FirmwarePreparationWorkspace
                            .create(archive)) {

                    Path directory = workspace.directory();

                    Files.write(
                        directory.resolve("system.sin"),
                        new byte[] {9}
                    );

                    expectFailure(
                        () -> workspace.extract(
                            "system.sin"
                        )
                    );

                    assertFalse(Files.exists(directory));
                }
            }
        );
    }

    @Test
    public void rejectsSymbolicLinkRedirection()
            throws Exception {

        Path outside = Files.createTempDirectory(
            "flashtool-outside-test-"
        );

        Path sentinel = outside.resolve("loader.sin");

        Files.write(sentinel, new byte[] {9, 8, 7});

        try {

            withArchive(
                Map.of(
                    "boot/loader.sin",
                    new byte[] {1, 2, 3}
                ),
                archive -> {

                    try (var workspace =
                            FirmwarePreparationWorkspace
                                .create(archive)) {

                        Path directory =
                            workspace.directory();

                        try {

                            Files.createSymbolicLink(
                                directory.resolve("boot"),
                                outside
                            );

                        } catch (
                            IOException
                            | UnsupportedOperationException ex
                        ) {

                            throw new SkipException(
                                "Symbolic links unavailable.",
                                ex
                            );
                        }

                        expectFailure(
                            () -> workspace.extract(
                                "boot/loader.sin"
                            )
                        );

                        assertFalse(Files.exists(directory));

                        assertEquals(
                            Files.readAllBytes(sentinel),
                            new byte[] {9, 8, 7}
                        );
                    }
                }
            );

        } finally {

            Files.deleteIfExists(sentinel);
            Files.deleteIfExists(outside);
        }
    }

    @Test
    public void repeatedCleanupIsSafe()
            throws Exception {

        withArchive(
            Map.of("system.sin", new byte[] {1}),
            archive -> {

                try (var workspace =
                        FirmwarePreparationWorkspace
                            .create(archive)) {

                    Path directory = workspace.directory();

                    workspace.extract("system.sin");

                    workspace.close();
                    workspace.close();

                    assertFalse(Files.exists(directory));
                }
            }
        );
    }

    @Test
    public void rejectsCorruptedEntryAndCleansWorkspace()
            throws Exception {

        Path archivePath = Files.createTempFile(
            "flashtool-corrupted-crc-", ".ftf"
        );

        byte[] content = {
            10, 20, 30, 40, 50, 60
        };

        try {

            CRC32 checksum = new CRC32();
            checksum.update(content);

            try (ZipOutputStream output =
                    new ZipOutputStream(
                        Files.newOutputStream(archivePath)
                    )) {

                ZipEntry entry =
                    new ZipEntry("system.sin");

                entry.setMethod(ZipEntry.STORED);
                entry.setSize(content.length);
                entry.setCompressedSize(content.length);
                entry.setCrc(checksum.getValue());

                output.putNextEntry(entry);
                output.write(content);
                output.closeEntry();
            }

            // Corrupt the stored payload without updating
            // the CRC recorded in the archive metadata.
            try (RandomAccessFile file =
                    new RandomAccessFile(
                        archivePath.toFile(), "rw"
                    )) {

                file.seek(26);

                int nameLength =
                    file.readUnsignedByte()
                    | (file.readUnsignedByte() << 8);

                int extraLength =
                    file.readUnsignedByte()
                    | (file.readUnsignedByte() << 8);

                long payloadOffset =
                    30L + nameLength + extraLength;

                file.seek(payloadOffset);
                file.writeByte(content[0] ^ 0xFF);
            }

            byte[] original =
                Files.readAllBytes(archivePath);

            try (JarFile archive =
                    new JarFile(archivePath.toFile())) {

                try (var workspace =
                        FirmwarePreparationWorkspace
                            .create(archive)) {

                    Path directory = workspace.directory();

                    try {

                        workspace.extract("system.sin");

                        fail(
                            "Corrupted archive entry was accepted."
                        );

                    } catch (IOException expected) {

                        assertTrue(
                            expected.getMessage()
                                .contains("CRC"),
                            expected.getMessage()
                        );
                    }

                    assertFalse(
                        Files.exists(directory),
                        "Failed extraction left a workspace."
                    );
                }
            }

            assertEquals(
                Files.readAllBytes(archivePath),
                original,
                "Original archive was modified."
            );

        } finally {

            Files.deleteIfExists(archivePath);
        }
    }
}