package org.flashtool.flashsystem;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.flashtool.system.XMLUpdate;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class SeusProductionIntegrationTest {

    @FunctionalInterface
    private interface CheckedAction {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface DirectoryAction {
        void run(Path root) throws Exception;
    }

    private static void withDirectory(
            DirectoryAction action) throws Exception {

        Path root = Files.createTempDirectory(
            "flashtool-production-test-"
        ).toRealPath();

        try {

            action.run(root);

        } finally {

            List<Path> paths;

            try (var stream = Files.walk(root)) {

                paths = stream.sorted(
                    Comparator.reverseOrder()
                ).collect(
                    java.util.stream.Collectors.toList()
                );
            }

            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static byte[] bytes(String value) {

        return value.getBytes(
            StandardCharsets.UTF_8
        );
    }

    private static byte[] zip(
            Map<String, byte[]> entries)
            throws IOException {

        ByteArrayOutputStream buffer =
            new ByteArrayOutputStream();

        try (ZipOutputStream archive =
                new ZipOutputStream(buffer)) {

            for (var entry : entries.entrySet()) {

                archive.putNextEntry(
                    new ZipEntry(entry.getKey())
                );

                archive.write(entry.getValue());
                archive.closeEntry();
            }
        }

        return buffer.toByteArray();
    }

    private static byte[] gzip(byte[] content)
            throws IOException {

        ByteArrayOutputStream buffer =
            new ByteArrayOutputStream();

        try (GZIPOutputStream stream =
                new GZIPOutputStream(buffer)) {

            stream.write(content);
        }

        return buffer.toByteArray();
    }

    private static void expectRejection(
            CheckedAction action) throws Exception {

        try {

            action.run();

        } catch (IOException expected) {

            return;
        }

        fail("Unsafe extraction was accepted.");
    }

    private static void assertNoWorkspace(Path root)
            throws IOException {

        try (var paths = Files.list(root)) {

            assertFalse(
                paths.anyMatch(path ->
                    path.getFileName().toString()
                        .startsWith("flashtool-seus-")
                ),
                "Temporary workspace was not removed."
            );
        }
    }

    @Test
    public void extractsMultipleFilesetsAndMergesMetadata()
            throws Exception {

        withDirectory(root -> {

            byte[] first = zip(Map.of(
                "system.sin", bytes("system payload"),
                "update.xml", bytes(
                    "<UPDATE><NOERASE>userdata</NOERASE></UPDATE>"
                )
            ));

            byte[] second = gzip(zip(Map.of(
                "kernel.sin", bytes("kernel payload"),
                "update.xml", bytes(
                    "<UPDATE><FACTORY_ONLY>cache</FACTORY_ONLY></UPDATE>"
                )
            )));

            Path a = Files.write(
                root.resolve("FILE_1"), first
            );

            Path b = Files.write(
                root.resolve("FILE_2"), second
            );

            Path output = SeusSinTool.decryptAndExtract(
                List.of(a, b),
                root.resolve("decrypted")
            );

            assertEquals(
                Files.readString(output.resolve("system.sin")),
                "system payload"
            );

            assertEquals(
                Files.readString(output.resolve("kernel.sin")),
                "kernel payload"
            );

            String noErase = new XMLUpdate(
                output.resolve("update.xml").toFile()
            ).getNoErase();

            List<String> protectedFiles =
                List.of(noErase.split(","));

            assertTrue(protectedFiles.contains("userdata"));
            assertTrue(protectedFiles.contains("cache"));

            assertFalse(
                Files.exists(output.resolve("update1.xml"))
            );

            assertEquals(Files.readAllBytes(a), first);
            assertEquals(Files.readAllBytes(b), second);

            assertNoWorkspace(root);
        });
    }

    @Test
    public void extractsNestedPartitionArchive()
            throws Exception {

        withDirectory(root -> {

            byte[] partition = zip(Map.of(
                "partition-image.sin",
                bytes("partition payload")
            ));

            byte[] original = zip(Map.of(
                "system.sin", bytes("system payload"),
                "partition.zip", partition
            ));

            Path source = Files.write(
                root.resolve("FILE_1"), original
            );

            Path output = SeusSinTool.decryptAndExtract(
                List.of(source),
                root.resolve("decrypted")
            );

            assertEquals(
                Files.readString(output.resolve(
                    "partition/partition-image.sin"
                )),
                "partition payload"
            );

            String metadata = Files.readString(
                output.resolve(
                    "partition/partition_delivery.xml"
                )
            );

            assertTrue(
                metadata.contains("partition-image.sin")
            );

            assertFalse(
                Files.exists(output.resolve("partition.zip"))
            );

            assertEquals(
                Files.readAllBytes(source), original
            );

            assertNoWorkspace(root);
        });
    }

    @Test
    public void preparesAlreadyDecryptedDownload()
            throws Exception {

        withDirectory(root -> {

            Path system = Files.writeString(
                root.resolve("system.sin"),
                "system payload"
            );

            Path boot = Files.createDirectory(
                root.resolve("boot")
            );

            Files.writeString(
                boot.resolve("boot.sin"),
                "boot payload"
            );

            byte[] partition = zip(Map.of(
                "partition-image.sin",
                bytes("partition payload")
            ));

            Path original = Files.write(
                root.resolve("partition.zip"),
                partition
            );

            Files.writeString(
                root.resolve("fwinfo.xml"),
                "<FWINFO/>"
            );

            Path output =
                SeusSinTool.prepareDownloadedDirectory(root);

            assertEquals(
                Files.readString(output.resolve("system.sin")),
                "system payload"
            );

            assertEquals(
                Files.readString(output.resolve("boot/boot.sin")),
                "boot payload"
            );

            assertTrue(Files.isRegularFile(
                output.resolve(
                    "partition/partition_delivery.xml"
                )
            ));

            assertFalse(
                Files.exists(output.resolve("fwinfo.xml"))
            );

            assertEquals(
                Files.readString(system),
                "system payload"
            );

            assertEquals(
                Files.readAllBytes(original), partition
            );

            assertNoWorkspace(root);
        });
    }

    @Test
    public void rollsBackWhenLaterFilesetIsUnsafe()
            throws Exception {

        withDirectory(root -> {

            Path first = Files.write(
                root.resolve("FILE_1"),
                zip(Map.of(
                    "system.sin", bytes("valid payload")
                ))
            );

            Path second = Files.write(
                root.resolve("FILE_2"),
                zip(Map.of(
                    "../escaped.sin", bytes("unsafe payload")
                ))
            );

            Path destination = root.resolve("decrypted");

            expectRejection(() ->
                SeusSinTool.decryptAndExtract(
                    List.of(first, second), destination
                )
            );

            assertFalse(Files.exists(destination));
            assertFalse(Files.exists(root.resolve("escaped.sin")));

            assertTrue(Files.isRegularFile(first));
            assertTrue(Files.isRegularFile(second));

            assertNoWorkspace(root);
        });
    }

    @Test
    public void rejectsDuplicateAcrossFilesets()
            throws Exception {

        withDirectory(root -> {

            Path first = Files.write(
                root.resolve("FILE_1"),
                zip(Map.of(
                    "system.sin", bytes("first")
                ))
            );

            Path second = Files.write(
                root.resolve("FILE_2"),
                zip(Map.of(
                    "system.sin", bytes("second")
                ))
            );

            Path destination = root.resolve("decrypted");

            expectRejection(() ->
                SeusSinTool.decryptAndExtract(
                    List.of(first, second), destination
                )
            );

            assertFalse(Files.exists(destination));
            assertNoWorkspace(root);
        });
    }

    @Test
    public void rejectsMalformedNestedArchive()
            throws Exception {

        withDirectory(root -> {

            Path source = Files.write(
                root.resolve("FILE_1"),
                zip(Map.of(
                    "system.sin", bytes("system payload"),
                    "partition.zip", bytes("not a ZIP archive")
                ))
            );

            Path destination = root.resolve("decrypted");

            expectRejection(() ->
                SeusSinTool.decryptAndExtract(
                    List.of(source), destination
                )
            );

            assertFalse(Files.exists(destination));
            assertNoWorkspace(root);
        });
    }

    @Test
    public void preservesExistingDecryptedDirectory()
            throws Exception {

        withDirectory(root -> {

            Path source = Files.write(
                root.resolve("FILE_1"),
                zip(Map.of(
                    "system.sin", bytes("new payload")
                ))
            );

            Path destination = Files.createDirectory(
                root.resolve("decrypted")
            );

            Path sentinel = Files.writeString(
                destination.resolve("system.sin"),
                "existing payload"
            );

            expectRejection(() ->
                SeusSinTool.decryptAndExtract(
                    List.of(source), destination
                )
            );

            assertEquals(
                Files.readString(sentinel),
                "existing payload"
            );

            assertNoWorkspace(root);
        });
    }

    @Test
    public void rejectsSymlinkedDownloadedFirmware()
            throws Exception {

        withDirectory(root -> {

            Path original = Files.writeString(
                root.resolve("original.txt"),
                "original payload"
            );

            Files.createSymbolicLink(
                root.resolve("system.sin"),
                original
            );

            expectRejection(() ->
                SeusSinTool.prepareDownloadedDirectory(root)
            );

            assertFalse(
                Files.exists(root.resolve("decrypted"))
            );

            assertEquals(
                Files.readString(original),
                "original payload"
            );

            assertNoWorkspace(root);
        });
    }
}