package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class SeusExtractionWorkspaceTest {

    @FunctionalInterface
    private interface TestAction {

        void run(Path directory) throws Exception;
    }

    @FunctionalInterface
    private interface Operation {

        void run() throws Exception;
    }

    private void withDirectory(TestAction action)
            throws Exception {

        Path directory = Files.createTempDirectory(
            "seus-workspace-test-"
        );

        try {

            action.run(directory);

            try (var paths = Files.list(directory)) {

                assertFalse(
                    paths.anyMatch(path ->
                        path.getFileName().toString()
                            .startsWith("flashtool-seus-")
                    ),
                    "Abandoned SEUS workspace."
                );
            }

        } finally {

            try (var paths = Files.walk(directory)) {

                for (Path path : paths.sorted(
                        Comparator.reverseOrder()
                    ).toList()) {

                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private Path zip(
            Path directory,
            String filename,
            String entry,
            byte[] data) throws IOException {

        Path archive = directory.resolve(filename);

        try (var output = new ZipOutputStream(
                Files.newOutputStream(archive))) {

            output.putNextEntry(new ZipEntry(entry));

            output.write(data);

            output.closeEntry();
        }

        return archive;
    }

    private void expectRejection(Operation operation)
            throws Exception {

        try {

            operation.run();

            fail("Expected workspace rejection.");

        } catch (IOException expected) {
            // Expected rejection.
        }
    }

    private void stageZip(
            SeusExtractionWorkspace workspace,
            Path source,
            String name) throws Exception {

        Path decoded = workspace.decode(source);

        Path extracted = workspace.unpackZip(decoded);

        workspace.addFile(
            extracted.resolve(name), name
        );
    }

    @Test
    public void publishesMultipleFilesetsTogether()
            throws Exception {

        withDirectory(directory -> {

            Path first = zip(
                directory, "FILE_1", "system.sin",
                new byte[] {1, 2, 3}
            );

            Path second = zip(
                directory, "FILE_2", "boot/boot.sin",
                new byte[] {4, 5}
            );

            byte[] originalFirst =
                Files.readAllBytes(first);

            byte[] originalSecond =
                Files.readAllBytes(second);

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(
                        destination
                    )) {

                stageZip(workspace, first, "system.sin");

                stageZip(
                    workspace, second, "boot/boot.sin"
                );

                assertFalse(Files.exists(destination));

                assertEquals(
                    workspace.publish(),
                    destination.toRealPath()
                );
            }

            assertEquals(
                Files.readAllBytes(
                    destination.resolve("system.sin")
                ),
                new byte[] {1, 2, 3}
            );

            assertEquals(
                Files.readAllBytes(
                    destination.resolve("boot/boot.sin")
                ),
                new byte[] {4, 5}
            );

            assertEquals(
                Files.readAllBytes(first), originalFirst
            );

            assertEquals(
                Files.readAllBytes(second), originalSecond
            );
        });
    }

    @Test
    public void enforcesCumulativeExtractionBudget()
            throws Exception {

        withDirectory(directory -> {

            Path source = zip(
                directory, "FILE_1", "system.sin",
                new byte[] {1, 2, 3}
            );

            long budget = Files.size(source) + 2;

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(
                        destination, budget
                    )) {

                Path decoded = workspace.decode(source);

                assertEquals(
                    workspace.remainingBytes(), 2L
                );

                expectRejection(
                    () -> workspace.unpackZip(decoded)
                );

                expectRejection(
                    () -> workspace.publish()
                );
            }

            assertFalse(Files.exists(destination));
        });
    }

    @Test
    public void rejectsCollisionsAcrossFilesets()
            throws Exception {

        withDirectory(directory -> {

            Path first = zip(
                directory, "FILE_1", "system.sin",
                new byte[] {1}
            );

            Path second = zip(
                directory, "FILE_2", "SYSTEM.SIN",
                new byte[] {2}
            );

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(
                        destination
                    )) {

                stageZip(workspace, first, "system.sin");

                expectRejection(() ->
                    stageZip(
                        workspace, second, "SYSTEM.SIN"
                    )
                );

                expectRejection(
                    () -> workspace.publish()
                );
            }

            assertFalse(Files.exists(destination));
        });
    }

    @Test
    public void rejectsFutureFilenameCollisions()
            throws Exception {

        withDirectory(directory -> {

            Path first = zip(
                directory, "FILE_1", "system.sin",
                new byte[] {1}
            );

            Path second = zip(
                directory, "FILE_2", "system.sinb",
                new byte[] {2}
            );

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(
                        destination
                    )) {

                stageZip(workspace, first, "system.sin");

                expectRejection(() ->
                    stageZip(
                        workspace, second, "system.sinb"
                    )
                );
            }

            assertFalse(Files.exists(destination));
        });
    }

    @Test
    public void preservesExistingDecryptedDirectory()
            throws Exception {

        withDirectory(directory -> {

            Path destination = Files.createDirectory(
                directory.resolve("decrypted")
            );

            Path sentinel =
                destination.resolve("existing.sin");

            Files.write(sentinel, new byte[] {9});

            expectRejection(() -> {

                try (var workspace =
                        new SeusExtractionWorkspace(
                            destination
                        )) {

                    fail("Existing directory was accepted.");
                }
            });

            assertEquals(
                Files.readAllBytes(sentinel),
                new byte[] {9}
            );
        });
    }

    @Test
    public void rejectsPublicationIfDestinationAppears()
            throws Exception {

        withDirectory(directory -> {

            Path source = zip(
                directory, "FILE_1", "system.sin",
                new byte[] {1}
            );

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(
                        destination
                    )) {

                stageZip(
                    workspace, source, "system.sin"
                );

                Files.createDirectory(destination);

                Files.write(
                    destination.resolve("existing.sin"),
                    new byte[] {9}
                );

                expectRejection(
                    () -> workspace.publish()
                );
            }

            assertEquals(
                Files.readAllBytes(
                    destination.resolve("existing.sin")
                ),
                new byte[] {9}
            );

            assertFalse(
                Files.exists(
                    destination.resolve("system.sin")
                )
            );
        });
    }

    @Test
    public void cleansUpWhenLaterArchiveIsUnsafe()
            throws Exception {

        withDirectory(directory -> {

            Path first = zip(
                directory, "FILE_1", "system.sin",
                new byte[] {1}
            );

            Path second = zip(
                directory, "FILE_2", "../outside.sin",
                new byte[] {2}
            );

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(
                        destination
                    )) {

                stageZip(workspace, first, "system.sin");

                expectRejection(() ->
                    workspace.unpackZip(
                        workspace.decode(second)
                    )
                );

                expectRejection(
                    () -> workspace.publish()
                );
            }

            assertFalse(Files.exists(destination));

            assertFalse(
                Files.exists(
                    directory.resolve("outside.sin")
                )
            );
        });
    }

    @Test
    public void publishesPartitionWithGeneratedMetadata()
            throws Exception {

        withDirectory(directory -> {

            Path source = zip(
                directory,
                "FILE_1",
                "partition-image.sin",
                new byte[] {1, 2, 3}
            );

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(destination)) {

                Path decoded = workspace.decode(source);

                long before = workspace.remainingBytes();

                Path extracted =
                    workspace.unpackPartitionZip(decoded);

                Path metadata = extracted.resolve(
                    "partition_delivery.xml"
                );

                assertTrue(Files.isRegularFile(metadata));

                assertEquals(
                    before - workspace.remainingBytes(),
                    3L + Files.size(metadata)
                );

                workspace.addFile(
                    extracted.resolve("partition-image.sin"),
                    "partition/partition-image.sin"
                );

                workspace.addFile(
                    metadata,
                    "partition/partition_delivery.xml"
                );

                workspace.publish();
            }

            String xml = Files.readString(
                destination.resolve(
                    "partition/partition_delivery.xml"
                )
            );

            assertTrue(
                xml.contains("partition-image.sin")
            );

            assertEquals(
                Files.readAllBytes(
                    destination.resolve(
                        "partition/partition-image.sin"
                    )
                ),
                new byte[] {1, 2, 3}
            );
        });
    }

    @Test
    public void includesPartitionMetadataInBudget()
            throws Exception {

        withDirectory(directory -> {

            Path source = zip(
                directory,
                "FILE_1",
                "partition-image.sin",
                new byte[] {1, 2, 3}
            );

            Path destination =
                directory.resolve("decrypted");

            long budget = Files.size(source) + 3;

            try (var workspace =
                    new SeusExtractionWorkspace(
                        destination, budget
                    )) {

                Path decoded = workspace.decode(source);

                expectRejection(
                    () -> workspace.unpackPartitionZip(decoded)
                );

                expectRejection(
                    () -> workspace.publish()
                );
            }

            assertFalse(Files.exists(destination));
        });
    }

    @Test
    public void rejectsNestedPartitionEntries()
            throws Exception {

        withDirectory(directory -> {

            Path source = zip(
                directory,
                "FILE_1",
                "nested/partition.sin",
                new byte[] {1}
            );

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(destination)) {

                Path decoded = workspace.decode(source);

                expectRejection(
                    () -> workspace.unpackPartitionZip(decoded)
                );
            }

            assertFalse(Files.exists(destination));
        });
    }

    @Test
    public void rejectsConflictingPartitionMetadata()
            throws Exception {

        withDirectory(directory -> {

            Path source = zip(
                directory,
                "FILE_1",
                "PARTITION_DELIVERY.XML",
                new byte[] {1}
            );

            Path destination =
                directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(destination)) {

                Path decoded = workspace.decode(source);

                expectRejection(
                    () -> workspace.unpackPartitionZip(decoded)
                );
            }

            assertFalse(Files.exists(destination));
        });
    }
}