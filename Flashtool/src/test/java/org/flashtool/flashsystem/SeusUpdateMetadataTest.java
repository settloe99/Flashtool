package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.flashtool.system.XMLUpdate;
import org.testng.Assert;
import org.testng.annotations.Test;

public class SeusUpdateMetadataTest {

    private interface WorkspaceTest {
        void run(Path directory) throws Exception;
    }

    private void withDirectory(WorkspaceTest test)
            throws Exception {

        Path directory = Files.createTempDirectory(
            "seus-update-test-"
        ).toRealPath();

        try {
            test.run(directory);
        } finally {

            try (var paths = Files.walk(directory)) {

                for (Path path : paths.sorted(
                        Comparator.reverseOrder()
                    ).toArray(Path[]::new)) {

                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private Path createArchive(
            Path directory,
            Map<String, String> entries) throws IOException {

        Path archive = directory.resolve("fileset.zip");

        try (var zip = new ZipOutputStream(
                Files.newOutputStream(archive))) {

            for (var entry : entries.entrySet()) {

                zip.putNextEntry(
                    new ZipEntry(entry.getKey())
                );

                zip.write(entry.getValue().getBytes(
                    StandardCharsets.UTF_8
                ));

                zip.closeEntry();
            }
        }

        return archive;
    }

    private void prepare(
            SeusExtractionWorkspace workspace,
            Path archive,
            Map<String, String> entries) throws Exception {

        Path decoded = workspace.decode(archive);
        Path extracted = workspace.unpackZip(decoded);

        for (String name : entries.keySet()) {

            workspace.addFile(
                extracted.resolve(name), name
            );
        }
    }

    @Test
    public void preservesAllProtectionInstructions()
            throws Exception {

        withDirectory(directory -> {

            Map<String, String> entries = Map.of(
                "update.xml",
                "<UPDATE>"
                    + "<NOERASE>system</NOERASE>"
                    + "<FACTORY_ONLY>partition</FACTORY_ONLY>"
                    + "<FIRST>one</FIRST>"
                    + "</UPDATE>",

                "update1.xml",
                "<UPDATE>"
                    + "<NOERASE>userdata</NOERASE>"
                    + "<FACTORY_ONLY>loader</FACTORY_ONLY>"
                    + "<SECOND>two</SECOND>"
                    + "</UPDATE>"
            );

            Path archive = createArchive(directory, entries);
            Path destination = directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(destination)) {

                prepare(workspace, archive, entries);
                workspace.publish();
            }

            Path merged = destination.resolve("update.xml");

            Assert.assertTrue(Files.isRegularFile(merged));

            Assert.assertFalse(Files.exists(
                destination.resolve("update1.xml")
            ));

            XMLUpdate update = new XMLUpdate(merged.toFile());

            var protections = Arrays.asList(
                update.getNoErase().split(",")
            );

            Assert.assertEquals(protections.size(), 4);

            Assert.assertTrue(protections.containsAll(
                Arrays.asList(
                    "system",
                    "partition",
                    "userdata",
                    "loader"
                )
            ));

            String xml = Files.readString(merged);

            Assert.assertTrue(xml.contains("<FIRST>one</FIRST>"));
            Assert.assertTrue(xml.contains("<SECOND>two</SECOND>"));
        });
    }

    @Test
    public void preservesSingleUpdateDocument()
            throws Exception {

        withDirectory(directory -> {

            String original =
                "<UPDATE><NOERASE>system</NOERASE></UPDATE>";

            Map<String, String> entries =
                Map.of("update.xml", original);

            Path archive = createArchive(directory, entries);
            Path destination = directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(destination)) {

                prepare(workspace, archive, entries);
                workspace.publish();
            }

            Assert.assertEquals(
                Files.readString(destination.resolve("update.xml")),
                original
            );
        });
    }

    private void assertRejected(Map<String, String> entries)
            throws Exception {

        withDirectory(directory -> {

            Path archive = createArchive(directory, entries);
            byte[] original = Files.readAllBytes(archive);

            Path destination = directory.resolve("decrypted");

            try (var workspace =
                    new SeusExtractionWorkspace(destination)) {

                prepare(workspace, archive, entries);

                try {
                    workspace.publish();
                    Assert.fail("Unsafe metadata was published.");
                } catch (IOException expected) {
                    Assert.assertFalse(Files.exists(destination));
                }

                try {
                    workspace.publish();
                    Assert.fail("Failed workspace was reusable.");
                } catch (IOException expected) {
                    Assert.assertFalse(Files.exists(destination));
                }
            }

            Assert.assertFalse(Files.exists(destination));

            Assert.assertTrue(Arrays.equals(
                original, Files.readAllBytes(archive)
            ));
        });
    }

    @Test
    public void rejectsMalformedSecondaryMetadata()
            throws Exception {

        assertRejected(Map.of(
            "update.xml", "<UPDATE/>",
            "update1.xml", "<UPDATE>"
        ));
    }

    @Test
    public void rejectsMalformedSingleMetadata()
            throws Exception {

        assertRejected(Map.of(
            "update.xml", "<UPDATE>"
        ));
    }

    @Test
    public void rejectsDoctype()
            throws Exception {

        assertRejected(Map.of(
            "update.xml", "<UPDATE/>",
            "update1.xml",
            "<!DOCTYPE UPDATE [<!ELEMENT UPDATE ANY>]>"
                + "<UPDATE/>"
        ));
    }

    @Test
    public void rejectsMismatchedRoots()
            throws Exception {

        assertRejected(Map.of(
            "update.xml", "<UPDATE/>",
            "update1.xml", "<OTHER/>"
        ));
    }

    @Test
    public void rejectsOrphanedSecondaryMetadata()
            throws Exception {

        assertRejected(Map.of(
            "update1.xml", "<UPDATE/>"
        ));
    }

    @Test
    public void rejectsUnexpectedAdditionalMetadata()
            throws Exception {

        assertRejected(Map.of(
            "update.xml", "<UPDATE/>",
            "update1.xml", "<UPDATE/>",
            "update2.xml", "<UPDATE/>"
        ));
    }
}
