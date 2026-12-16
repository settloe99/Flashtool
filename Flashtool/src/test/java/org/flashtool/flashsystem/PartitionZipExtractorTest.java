package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.flashtool.gui.tools.XMLPartitionDelivery;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class PartitionZipExtractorTest {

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
            "partition-extractor-test-"
        );

        Path archive =
            folder.resolve("partition.zip");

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
                original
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

            PartitionZipExtractor.extract(
                archive, destination
            );

            fail("Expected partition archive rejection.");

        } catch (IOException expected) {
            // Expected rejection.
        }
    }

    @Test
    public void extractsValidPartitionArchive()
            throws Exception {

        withArchive(
            Map.of(
                "partition.sin", new byte[] {1, 2},
                "second.sin", new byte[] {3, 4}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("partition");

                PartitionZipExtractor.extract(
                    archive, destination
                );

                assertEquals(
                    Files.readAllBytes(
                        destination.resolve(
                            "partition.sin"
                        )
                    ),
                    new byte[] {1, 2}
                );

                var delivery =
                    new XMLPartitionDelivery(
                        destination.resolve(
                            "partition_delivery.xml"
                        ).toFile()
                    );

                assertEquals(
                    new HashSet<>(
                        Collections.list(
                            delivery.getFiles()
                        )
                    ),
                    Set.of(
                        "partition.sin",
                        "second.sin"
                    )
                );
            }
        );
    }

    @Test
    public void preservesOriginalFilenameAndEscapesXml()
            throws Exception {

        withArchive(
            Map.of(
                "image&one.sinb",
                new byte[] {1}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("partition");

                PartitionZipExtractor.extract(
                    archive, destination
                );

                assertTrue(
                    Files.exists(
                        destination.resolve(
                            "image&one.sinb"
                        )
                    )
                );

                var delivery =
                    new XMLPartitionDelivery(
                        destination.resolve(
                            "partition_delivery.xml"
                        ).toFile()
                    );

                assertEquals(
                    delivery.getFiles().nextElement(),
                    "image&one.sinb"
                );
            }
        );
    }

    @Test
    public void rejectsTraversal()
            throws Exception {

        withArchive(
            Map.of(
                "../outside.sin",
                new byte[] {1}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("partition");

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
    public void rejectsGeneratedXmlCollision()
            throws Exception {

        withArchive(
            Map.of(
                "PARTITION_DELIVERY.XML",
                new byte[] {1}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("partition");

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
    public void rejectsConvertedFilenameCollision()
            throws Exception {

        withArchive(
            Map.of(
                "partition.sin", new byte[] {1},
                "partition.sinb", new byte[] {2}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("partition");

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
    public void preservesExistingDestination()
            throws Exception {

        withArchive(
            Map.of(
                "partition.sin",
                new byte[] {1}
            ),
            (folder, archive) -> {

                Path destination =
                    Files.createDirectory(
                        folder.resolve("partition")
                    );

                Path sentinel =
                    destination.resolve("existing.sin");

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

                assertFalse(
                    Files.exists(
                        destination.resolve(
                            "partition.sin"
                        )
                    )
                );
            }
        );
    }

    @Test
    public void rejectsNestedPartitionEntries()
            throws Exception {

        withArchive(
            Map.of(
                "nested/partition.sin",
                new byte[] {1}
            ),
            (folder, archive) -> {

                Path destination =
                    folder.resolve("partition");

                expectRejection(
                    archive, destination
                );

                assertFalse(
                    Files.exists(destination)
                );
            }
        );
    }
}