package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class SecureZipExtractorTest {

    @FunctionalInterface
    private interface TestAction {

        void run(Path folder, Path archive)
            throws Exception;
    }

    private void withArchive(
            Map<String, byte[]> entries,
            TestAction action)
            throws Exception {

        Path folder = Files.createTempDirectory(
            "secure-zip-test-"
        );

        Path archive = folder.resolve("source.zip");

        try {

            try (var output = new ZipOutputStream(
                    Files.newOutputStream(archive))) {

                for (var entry : entries.entrySet()) {

                    output.putNextEntry(
                        new ZipEntry(entry.getKey())
                    );

                    output.write(entry.getValue());

                    output.closeEntry();
                }
            }

            byte[] original =
                Files.readAllBytes(archive);

            action.run(folder, archive);

            assertEquals(
                Files.readAllBytes(archive),
                original,
                "Source archive was modified."
            );

            try (var paths = Files.list(folder)) {

                assertFalse(
                    paths.anyMatch(path ->
                        path.getFileName().toString()
                            .startsWith(
                                "flashtool-prepared-"
                            )
                    ),
                    "Abandoned extraction workspace."
                );
            }

        } finally {

            try (var paths = Files.walk(folder)) {

                for (Path path : paths.sorted(
                        Comparator.reverseOrder())
                        .toList()) {

                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private void expectRejection(
            Path archive,
            Path destination)
            throws Exception {

        try {

            SecureZipExtractor.extractNewDirectory(
                archive, destination
            );

            fail("Expected ZIP extraction rejection.");

        } catch (IOException expected) {
            // Expected rejection.
        }
    }

    @Test
    public void extractsNestedFiles()
            throws Exception {

        withArchive(
            Map.of(
                "boot/loader.sin",
                new byte[] {1, 2, 3},

                "system.sin",
                new byte[] {4, 5, 6}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("output");

                SecureZipExtractor.extractNewDirectory(
                    archive, destination
                );

                assertEquals(
                    Files.readAllBytes(
                        destination.resolve(
                            "boot/loader.sin"
                        )
                    ),
                    new byte[] {1, 2, 3}
                );

                assertEquals(
                    Files.readAllBytes(
                        destination.resolve("system.sin")
                    ),
                    new byte[] {4, 5, 6}
                );
            }
        );
    }

    @Test
    public void preservesExplicitEmptyDirectories()
            throws Exception {

        withArchive(
            Map.of(
                "empty/", new byte[0],
                "system.sin", new byte[] {1}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("output");

                SecureZipExtractor.extractNewDirectory(
                    archive, destination
                );

                assertTrue(
                    Files.isDirectory(
                        destination.resolve("empty")
                    )
                );
            }
        );
    }

    @Test
    public void preservesOriginalFirmwareFilenames()
            throws Exception {

        withArchive(
            Map.of(
                "system.sinb", new byte[] {1},
                "preset.tab", new byte[] {2}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("output");

                SecureZipExtractor.extractNewDirectory(
                    archive, destination
                );

                assertTrue(
                    Files.exists(
                        destination.resolve("system.sinb")
                    )
                );

                assertTrue(
                    Files.exists(
                        destination.resolve("preset.tab")
                    )
                );

                assertFalse(
                    Files.exists(
                        destination.resolve("system.sin")
                    )
                );
            }
        );
    }

    @Test
    public void rejectsTraversalWithoutPublishing()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1},
                "../outside.sin", new byte[] {2}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("output");

                expectRejection(
                    archive, destination
                );

                assertFalse(
                    Files.exists(destination)
                );

                assertFalse(
                    Files.exists(
                        folder.resolve("outside.sin")
                    )
                );
            }
        );
    }

    @Test
    public void preservesExistingDestination()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1}
            ),
            (folder, archive) -> {

                Path destination =
                    Files.createDirectory(
                        folder.resolve("output")
                    );

                Path sentinel =
                    destination.resolve("system.sin");

                Files.write(
                    sentinel,
                    new byte[] {9, 8, 7}
                );

                expectRejection(
                    archive, destination
                );

                assertEquals(
                    Files.readAllBytes(sentinel),
                    new byte[] {9, 8, 7}
                );
            }
        );
    }

    @Test
    public void rejectsCaseInsensitiveCollisions()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1},
                "SYSTEM.SIN", new byte[] {2}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("output");

                expectRejection(
                    archive, destination
                );

                assertFalse(
                    Files.exists(destination)
                );
            }
        );
    }

    @Test
    public void rejectsFutureFilenameCollision()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1},
                "system.sinb", new byte[] {2}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("output");

                expectRejection(
                    archive, destination
                );

                assertFalse(
                    Files.exists(destination)
                );
            }
        );
    }

    @Test
    public void reportsPlannedExtractionSize()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1, 2, 3},
                "boot.sin", new byte[] {4, 5}
            ),
            (folder, archive) -> {

                try (
                    JarFile jar =
                        new JarFile(archive.toFile());

                    var workspace =
                        FirmwarePreparationWorkspace
                            .createForDownload(
                                jar, folder, 5
                            )
                ) {

                    assertEquals(
                        workspace.plannedExtractionSize(),
                        5L
                    );

                    workspace.extractAll();
                }
            }
        );
    }

    @Test
    public void rejectsArchiveExceedingRemainingBudget()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1, 2, 3},
                "boot.sin", new byte[] {4, 5}
            ),
            (folder, archive) -> {

                try (JarFile jar =
                        new JarFile(archive.toFile())) {

                    try (var workspace =
                            FirmwarePreparationWorkspace
                                .createForDownload(
                                    jar, folder, 4
                                )) {

                        fail(
                            "Archive exceeded remaining budget."
                        );

                    } catch (IOException expected) {
                        // Expected rejection.
                    }
                }
            }
        );
    }

    @Test
    public void rejectsExhaustedExtractionBudget()
            throws Exception {

        withArchive(
            Map.of(
                "system.sin", new byte[] {1}
            ),
            (folder, archive) -> {

                try (JarFile jar =
                        new JarFile(archive.toFile())) {

                    try (var workspace =
                            FirmwarePreparationWorkspace
                                .createForDownload(
                                    jar, folder, 0
                                )) {

                        fail(
                            "Exhausted budget was accepted."
                        );

                    } catch (IOException expected) {
                        // Expected rejection.
                    }
                }
            }
        );
    }

}