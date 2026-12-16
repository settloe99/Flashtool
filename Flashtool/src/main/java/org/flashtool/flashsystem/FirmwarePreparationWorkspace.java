package org.flashtool.flashsystem;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.CRC32;

public final class FirmwarePreparationWorkspace
        implements AutoCloseable {

    private static final int MAX_ENTRIES = 10000;

    private static final long MAX_ENTRY_SIZE =
        8L * 1024 * 1024 * 1024;

    private static final long MAX_ARCHIVE_SIZE =
        32L * 1024 * 1024 * 1024;

    private record PlannedEntry(
        JarEntry entry,
        String destination
    ) {
    }

    private final JarFile archive;

    private final Path directory;

    private final Map<String, PlannedEntry> entries;

    private final Map<String, Path> extracted =
        new HashMap<>();

    private boolean closed = false;

    private FirmwarePreparationWorkspace(
            JarFile archive,
            Path directory,
            Map<String, PlannedEntry> entries) {

        this.archive = archive;
        this.directory = directory;
        this.entries = Map.copyOf(entries);
    }

    public static FirmwarePreparationWorkspace create(
            JarFile archive) throws IOException {

        return create(
            archive,
            MAX_ENTRY_SIZE,
            MAX_ARCHIVE_SIZE
        );
    }

    static FirmwarePreparationWorkspace create(
            JarFile archive,
            long maxEntrySize,
            long maxArchiveSize) throws IOException {

        return create(
            archive,
            maxEntrySize,
            maxArchiveSize,
            null,
            true
        );
    }

    static FirmwarePreparationWorkspace createForDownload(
            JarFile archive,
            Path parent) throws IOException {

        return createForDownload(
            archive,
            parent,
            MAX_ARCHIVE_SIZE
        );
    }

    static FirmwarePreparationWorkspace createForDownload(
            JarFile archive,
            Path parent,
            long remainingBudget) throws IOException {

        require(
            remainingBudget > 0,
            "Archive extraction budget exhausted."
        );

        return create(
            archive,
            Math.min(MAX_ENTRY_SIZE, remainingBudget),
            Math.min(MAX_ARCHIVE_SIZE, remainingBudget),
            parent,
            false
        );
    }

    synchronized long plannedExtractionSize() {

        long total = 0;

        for (PlannedEntry planned : entries.values()) {
            total += planned.entry().getSize();
        }

        return total;
    }

    private static FirmwarePreparationWorkspace create(
            JarFile archive,
            long maxEntrySize,
            long maxArchiveSize,
            Path parent,
            boolean convertFilenames)
            throws IOException {

        FirmwareArchivePaths.Plan plan =
            new FirmwareArchivePaths.Plan();

        FirmwareArchivePaths.Plan convertedPlan =
            new FirmwareArchivePaths.Plan();


        Map<String, PlannedEntry> entries =
            new HashMap<>();

        long totalSize = 0;

        int count = 0;

        var enumeration = archive.entries();

        while (enumeration.hasMoreElements()) {

            JarEntry entry = enumeration.nextElement();

            count++;

            require(
                count <= MAX_ENTRIES,
                "Firmware archive contains too many entries."
            );

            String destination = plan.register(
                entry.getName(),
                entry.isDirectory(),
                convertFilenames
            );

            if (!convertFilenames) {

                convertedPlan.register(
                    entry.getName(),
                    entry.isDirectory()
                );
            }

            long size = entry.getSize();

            require(
                size >= 0 && size <= maxEntrySize,
                "Invalid archive entry size: "
                    + entry.getName()
            );

            require(
                size <= maxArchiveSize - totalSize,
                "Firmware archive exceeds extraction limit."
            );

            totalSize += size;

            if (entry.isDirectory()) {

                require(
                    size == 0,
                    "Directory entry contains unexpected data."
                );

                continue;
            }

            require(
                entry.getCrc() >= 0,
                "Archive entry has no CRC: "
                    + entry.getName()
            );

            entries.put(
                entry.getName(),
                new PlannedEntry(entry, destination)
            );
        }

        require(
            !entries.isEmpty(),
            "Firmware archive contains no files."
        );

        // No workspace is created until the entire
        // archive has passed preliminary validation.
        Path directory;

        if (parent == null) {

            directory = Files.createTempDirectory(
                "flashtool-prepared-"
            );

        } else {

            directory = Files.createTempDirectory(
                parent,
                "flashtool-prepared-"
            );
        }

        directory = directory.toAbsolutePath().normalize();

        return new FirmwarePreparationWorkspace(
            archive,
            directory,
            entries
        );
    }

    public Path directory() {

        return directory;
    }

    synchronized Path extract(
            JarFile source, String name)
            throws IOException {

        require(
            source == archive,
            "Firmware entry belongs to a different archive."
        );

        return extract(name);
    }

    synchronized void extractAll() throws IOException {

        require(
            !closed,
            "Firmware preparation workspace is closed."
        );

        try {

            var enumeration = archive.entries();

            while (enumeration.hasMoreElements()) {

                JarEntry entry = enumeration.nextElement();

                if (entry.isDirectory()) {

                    String name =
                        FirmwareArchivePaths.destinationName(
                            entry.getName(), true
                        );

                    Path destination =
                        directory.resolve(name).normalize();

                    require(
                        destination.startsWith(directory)
                            && !destination.equals(directory),
                        "Archive directory escapes workspace."
                    );

                    ensureSafeDirectories(destination);

                } else {

                    extract(entry.getName());
                }
            }

        } catch (IOException | RuntimeException ex) {

            try {

                close();

            } catch (IOException cleanupError) {

                ex.addSuppressed(cleanupError);
            }

            throw ex;
        }
    }

    public synchronized Path extract(String name)
            throws IOException {

        require(
            !closed,
            "Firmware preparation workspace is closed."
        );

        try {

            return extractEntry(name);

        } catch (IOException | RuntimeException ex) {

            try {

                close();

            } catch (IOException cleanupError) {

                ex.addSuppressed(cleanupError);
            }

            throw ex;
        }
    }

    private Path extractEntry(String name)
            throws IOException {

        PlannedEntry planned = entries.get(name);

        require(
            planned != null,
            "Archive entry was not approved: " + name
        );

        Path destination = directory.resolve(
            planned.destination()
        ).normalize();

        require(
            destination.startsWith(directory)
                && !destination.equals(directory),
            "Archive destination escapes workspace."
        );

        ensureSafeDirectories(destination.getParent());

        Path previous = extracted.get(name);

        if (previous != null) {

            require(
                Files.isRegularFile(
                    previous,
                    LinkOption.NOFOLLOW_LINKS
                ),
                "Previously extracted file is no longer safe."
            );

            // Repeated references to the same archive
            // entry do not cause another extraction.
            return previous;
        }

        long expectedSize = planned.entry().getSize();

        long availableSpace = Files.getFileStore(
            directory
        ).getUsableSpace();

        require(
            expectedSize <= availableSpace,
            "Insufficient disk space to extract: " + name
        );

        long copied = 0;

        CRC32 checksum = new CRC32();

        byte[] buffer = new byte[64 * 1024];

        try (
            InputStream input =
                archive.getInputStream(planned.entry());

            OutputStream output =
                Files.newOutputStream(
                    destination,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE,
                    LinkOption.NOFOLLOW_LINKS
                )
        ) {

            int read;

            while ((read = input.read(buffer)) != -1) {

                require(
                    read > 0,
                    "Archive extraction made no progress."
                );

                require(
                    read <= expectedSize - copied,
                    "Archive entry exceeds declared size."
                );

                output.write(buffer, 0, read);

                checksum.update(buffer, 0, read);

                copied += read;
            }
        }

        require(
            copied == expectedSize,
            "Extracted file size does not match archive."
        );

        require(
            checksum.getValue() == planned.entry().getCrc(),
            "Archive entry CRC verification failed: " + name
        );

        extracted.put(name, destination);

        return destination;
    }

    private void ensureSafeDirectories(Path parent)
            throws IOException {

        require(
            Files.isDirectory(
                directory,
                LinkOption.NOFOLLOW_LINKS
            ),
            "Firmware workspace is not a safe directory."
        );

        Path current = directory;

        for (Path segment : directory.relativize(parent)) {

            current = current.resolve(segment);

            if (Files.notExists(
                    current,
                    LinkOption.NOFOLLOW_LINKS)) {

                Files.createDirectory(current);
            }

            require(
                Files.isDirectory(
                    current,
                    LinkOption.NOFOLLOW_LINKS
                ),
                "Unsafe archive destination directory: "
                    + current
            );
        }
    }

    @Override
    public synchronized void close()
            throws IOException {

        closed = true;

        extracted.clear();

        if (Files.notExists(
                directory,
                LinkOption.NOFOLLOW_LINKS)) {

            return;
        }

        // walkFileTree does not follow symbolic links
        // unless explicitly requested.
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

    private static void require(
            boolean condition,
            String message) throws IOException {

        if (!condition) {
            throw new IOException(message);
        }
    }
}