package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.GeneralSecurityException;
import java.util.jar.JarFile;

import java.io.ByteArrayOutputStream;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Locale;

import javax.xml.parsers.ParserConfigurationException;

import org.flashtool.gui.tools.SecureFirmwareXml;
import org.flashtool.xmlcombiner.XmlCombiner;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.input.DOMBuilder;
import org.jdom2.output.XMLOutputter;
import org.xml.sax.SAXException;

import org.flashtool.system.SeusFilesetDecoder;

final class SeusExtractionWorkspace
        implements AutoCloseable {

    static final long MAX_TOTAL_BYTES =
        32L * 1024 * 1024 * 1024;

    private static final long MAX_FILESET_BYTES =
        8L * 1024 * 1024 * 1024;

    private final Path root;
    private final Path scratch;
    private final Path output;
    private final Path destination;

    private final FirmwareArchivePaths.Plan paths =
        new FirmwareArchivePaths.Plan();

    private final FirmwareArchivePaths.Plan convertedPaths =
        new FirmwareArchivePaths.Plan();

    private long remainingBytes;
    private int remainingEntries = 10000;
    private int sequence;
    private int publishedFiles;

    private boolean failed;
    private boolean published;
    private boolean closed;

    SeusExtractionWorkspace(Path destination)
            throws IOException {

        this(destination, MAX_TOTAL_BYTES);
    }

    SeusExtractionWorkspace(
            Path destination,
            long budget) throws IOException {

        require(budget > 0, "Invalid extraction budget.");

        Path requested =
            destination.toAbsolutePath().normalize();

        require(
            requested.getParent() != null,
            "Invalid extraction destination."
        );

        Path parent =
            requested.getParent().toRealPath();

        this.destination =
            parent.resolve(requested.getFileName());

        require(
            Files.notExists(
                this.destination,
                LinkOption.NOFOLLOW_LINKS
            ),
            "Decrypted destination already exists: "
                + this.destination
        );

        remainingBytes = Math.min(
            budget, MAX_TOTAL_BYTES
        );

        root = Files.createTempDirectory(
            parent, "flashtool-seus-"
        );

        try {

            scratch = Files.createDirectory(
                root.resolve("scratch")
            );

            output = Files.createDirectory(
                root.resolve("output")
            );

        } catch (IOException | RuntimeException ex) {

            try {
                deleteTree(root);
            } catch (IOException cleanup) {
                ex.addSuppressed(cleanup);
            }

            throw ex;
        }
    }

    Path decode(Path source)
            throws IOException, GeneralSecurityException {

        ensureActive();

        try {

            Path decoded = scratch.resolve(
                "decoded-" + sequence++
            );

            long limit = Math.min(
                remainingBytes,
                MAX_FILESET_BYTES
            );

            limit = Math.min(
                limit,
                Files.getFileStore(root).getUsableSpace()
            );

            SeusFilesetDecoder.decode(
                source, decoded, limit
            );

            remainingBytes -= Files.size(decoded);

            return decoded;

        } catch (
                IOException
                | GeneralSecurityException
                | RuntimeException ex) {

            failed = true;
            throw ex;
        }
    }

    Path unpackZip(Path source)
            throws IOException {

        return unpackZip(source, false);
    }

    Path unpackPartitionZip(Path source)
            throws IOException {

        return unpackZip(source, true);
    }

    private Path unpackZip(
            Path source,
            boolean partition) throws IOException {

        ensureActive();

        try {

            requireScratchFile(source);

            Path extracted = scratch.resolve(
                "archive-" + sequence++
            );

            try (
                JarFile archive =
                    new JarFile(source.toFile())
            ) {

                long entryCount =
                    (long) archive.size()
                    + (partition ? 1 : 0);

                require(
                    entryCount <= remainingEntries,
                    "Cumulative archive entry limit exceeded."
                );

                try (
                    var workspace =
                        FirmwarePreparationWorkspace
                            .createForDownload(
                                archive,
                                scratch,
                                remainingBytes
                            )
                ) {

                    long size =
                        workspace.plannedExtractionSize();

                    byte[] metadata = partition
                        ? PartitionZipExtractor.deliveryXml(
                            PartitionZipExtractor
                                .validateEntries(archive)
                        )
                        : new byte[0];

                    require(
                        metadata.length <= remainingBytes - size,
                        "Generated metadata exceeds extraction budget."
                    );

                    require(
                        size + metadata.length
                            <= Files.getFileStore(root)
                                .getUsableSpace(),
                        "Insufficient disk space for extraction."
                    );

                    workspace.extractAll();

                    if (partition) {

                        Files.write(
                            workspace.directory().resolve(
                                "partition_delivery.xml"
                            ),
                            metadata,
                            java.nio.file.StandardOpenOption.CREATE_NEW,
                            java.nio.file.StandardOpenOption.WRITE,
                            LinkOption.NOFOLLOW_LINKS
                        );
                    }

                    Files.move(
                        workspace.directory(),
                        extracted
                    );

                    remainingBytes -= size + metadata.length;
                    remainingEntries -= (int) entryCount;
                }
            }

            return extracted;

        } catch (IOException | RuntimeException ex) {

            failed = true;
            throw ex;
        }
    }

    void addFile(
            Path source,
            String relativeName) throws IOException {

        ensureActive();

        try {

            requireScratchFile(source);

            String name = paths.register(
                relativeName, false, false
            );

            // Reject collisions that would occur later
            // during firmware filename conversion.
            convertedPaths.register(
                relativeName, false
            );

            Path target =
                output.resolve(name).normalize();

            require(
                target.startsWith(output)
                    && !target.equals(output),
                "Output path escapes workspace."
            );

            Files.createDirectories(
                target.getParent()
            );

            Files.move(source, target);

            publishedFiles++;

        } catch (IOException | RuntimeException ex) {

            failed = true;
            throw ex;
        }
    }

    Path copyPlain(Path source) throws IOException {

        ensureActive();

        try {

            require(
                Files.isRegularFile(
                    source, LinkOption.NOFOLLOW_LINKS
                ),
                "Invalid downloaded firmware file."
            );

            require(
                remainingEntries > 0,
                "Cumulative entry limit exceeded."
            );

            long limit = Math.min(
                remainingBytes,
                MAX_FILESET_BYTES
            );

            limit = Math.min(
                limit,
                Files.getFileStore(root).getUsableSpace()
            );

            require(
                Files.size(source) <= limit,
                "Downloaded file exceeds extraction budget."
            );

            Path target = scratch.resolve(
                "plain-" + sequence++
            );

            long total = 0;

            try (
                var input = Files.newInputStream(
                    source, LinkOption.NOFOLLOW_LINKS
                );

                var stream = Files.newOutputStream(
                    target,
                    java.nio.file.StandardOpenOption.CREATE_NEW,
                    java.nio.file.StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS
                )
            ) {

                byte[] buffer = new byte[65536];

                int count;

                while ((count = input.read(buffer)) != -1) {

                    require(
                        count <= limit - total,
                        "Downloaded file exceeds extraction budget."
                    );

                    stream.write(buffer, 0, count);

                    total += count;
                }
            }

            require(total > 0, "Downloaded file is empty.");

            remainingBytes -= total;
            remainingEntries--;

            return target;

        } catch (IOException | RuntimeException ex) {

            failed = true;
            throw ex;
        }
    }

    void addDownloadFile(
            Path source,
            String relativeName) throws IOException {

        ensureActive();

        if (relativeName.equalsIgnoreCase("update.xml")) {

            relativeName = Files.exists(
                output.resolve("update.xml"),
                LinkOption.NOFOLLOW_LINKS
            ) ? "update1.xml" : "update.xml";

        } else if (
                relativeName.equalsIgnoreCase("update1.xml")) {

            relativeName = "update1.xml";
        }

        addFile(source, relativeName);
    }

    long remainingBytes() {
        return remainingBytes;
    }

    Path publish() throws IOException {

        ensureActive();

        try {

            require(
                publishedFiles > 0,
                "No firmware files have been prepared."
            );

            require(
                Files.notExists(
                    destination,
                    LinkOption.NOFOLLOW_LINKS
                ),
                "Decrypted destination already exists."
            );

            mergeUpdateMetadata();

            deleteTree(scratch);

            Files.move(output, destination);

            published = true;

            return destination;

        } catch (IOException | RuntimeException ex) {

            failed = true;
            throw ex;
        }
    }

        private static boolean isProtection(Element element) {

        return element.getName().equals("NOERASE")
            || element.getName().equals("FACTORY_ONLY");
    }

    private void mergeUpdateMetadata() throws IOException {

        Path primary = null;
        Path secondary = null;

        try (var entries = Files.newDirectoryStream(output)) {

            for (Path path : entries) {

                String name = path.getFileName()
                    .toString()
                    .toLowerCase(Locale.ROOT);

                if (name.equals("update.xml")) {

                    require(primary == null,
                        "Duplicate primary update metadata.");

                    primary = path;

                } else if (name.equals("update1.xml")) {

                    require(secondary == null,
                        "Duplicate secondary update metadata.");

                    secondary = path;

                } else if (name.matches("update[0-9]+\\.xml")) {

                    throw new IOException(
                        "Unsupported additional update metadata: "
                            + name
                    );
                }
            }
        }

        if (primary == null && secondary == null) {
            return;
        }

        require(primary != null,
            "Secondary update metadata has no primary document.");

        require(
            Files.isRegularFile(
                primary, LinkOption.NOFOLLOW_LINKS
            ),
            "Invalid primary update metadata."
        );

        try {

            Document first =
                SecureFirmwareXml.read(primary.toFile());

            if (secondary == null) {
                return;
            }

            require(
                Files.isRegularFile(
                    secondary, LinkOption.NOFOLLOW_LINKS
                ),
                "Invalid secondary update metadata."
            );

            Document second =
                SecureFirmwareXml.read(secondary.toFile());

            Element firstRoot = first.getRootElement();
            Element secondRoot = second.getRootElement();

            require(
                firstRoot.getName().equals(secondRoot.getName())
                    && firstRoot.getNamespaceURI().equals(
                        secondRoot.getNamespaceURI()
                    ),
                "Update metadata document roots do not match."
            );

            var protections = new ArrayList<Element>();

            for (Document document :
                    new Document[] { first, second }) {

                for (Element element :
                        document.getRootElement().getChildren()) {

                    if (isProtection(element)) {
                        protections.add(element.clone());
                    }
                }
            }

            XmlCombiner combiner = new XmlCombiner();

            combiner.combine(primary);
            combiner.combine(secondary);

            Document merged = new DOMBuilder().build(
                combiner.buildDocument()
            );

            Element mergedRoot = merged.getRootElement();

            require(
                mergedRoot.getName().equals(firstRoot.getName())
                    && mergedRoot.getNamespaceURI().equals(
                        firstRoot.getNamespaceURI()
                    ),
                "Merged update metadata has an unexpected root."
            );

            // Replace generic merge results for protection
            // instructions with the complete original set.
            for (Element element :
                    new ArrayList<>(mergedRoot.getChildren())) {

                if (isProtection(element)) {
                    element.detach();
                }
            }

            for (Element protection : protections) {
                mergedRoot.addContent(protection);
            }

            ByteArrayOutputStream buffer =
                new ByteArrayOutputStream();

            new XMLOutputter().output(merged, buffer);

            byte[] metadata = buffer.toByteArray();

            require(
                metadata.length <= SecureFirmwareXml.MAX_XML_BYTES,
                "Merged update metadata exceeds XML size limit."
            );

            require(
                metadata.length <= remainingBytes,
                "Merged metadata exceeds extraction budget."
            );

            require(
                metadata.length <= Files.getFileStore(root)
                    .getUsableSpace(),
                "Insufficient disk space for merged metadata."
            );

            Path temporary = scratch.resolve(
                "merged-update-" + sequence++
            );

            Files.write(
                temporary,
                metadata,
                java.nio.file.StandardOpenOption.CREATE_NEW,
                java.nio.file.StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS
            );

            // Validate the serialized result before replacing
            // either staged source document.
            SecureFirmwareXml.read(temporary.toFile());

            Files.move(
                temporary,
                primary,
                StandardCopyOption.REPLACE_EXISTING
            );

            Files.delete(secondary);

            remainingBytes -= metadata.length;

        } catch (
                JDOMException
                | ParserConfigurationException
                | SAXException ex) {

            throw new IOException(
                "Unable to merge firmware update metadata.",
                ex
            );
        }
    }

    private void requireScratchFile(Path source)
            throws IOException {

        Path normalized =
            source.toAbsolutePath().normalize();

        require(
            normalized.startsWith(scratch)
                && !normalized.equals(scratch)
                && Files.isRegularFile(
                    normalized,
                    LinkOption.NOFOLLOW_LINKS
                ),
            "Source is not an isolated workspace file."
        );
    }

    private void ensureActive() throws IOException {

        require(
            !closed && !failed && !published,
            "SEUS extraction workspace is not active."
        );
    }

    private static void require(
            boolean condition,
            String message) throws IOException {

        if (!condition) {
            throw new IOException(message);
        }
    }

    @Override
    public void close() throws IOException {

        closed = true;

        deleteTree(root);
    }

    private static void deleteTree(Path directory)
            throws IOException {

        if (Files.notExists(
                directory,
                LinkOption.NOFOLLOW_LINKS)) {

            return;
        }

        Files.walkFileTree(
            directory,
            new SimpleFileVisitor<Path>() {

                @Override
                public FileVisitResult visitFile(
                        Path file,
                        BasicFileAttributes attributes)
                        throws IOException {

                    Files.delete(file);

                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(
                        Path dir,
                        IOException error)
                        throws IOException {

                    if (error != null) {
                        throw error;
                    }

                    Files.delete(dir);

                    return FileVisitResult.CONTINUE;
                }
            }
        );
    }
}