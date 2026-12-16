package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class LegacyFirmwareBatch {

    private static final int MAX_ENTRIES = 10000;

    private static final long MAX_OUTPUT_SIZE =
        32L * 1024 * 1024 * 1024;

    private LegacyFirmwareBatch() {
    }

    @FunctionalInterface
    interface Decoder {

        void decode(
            Path source,
            Path scratch,
            Path output
        ) throws Exception;
    }

    @FunctionalInterface
    interface Finalizer {

        void finish(Path output)
            throws Exception;
    }

    static Path process(
            List<Path> sources,
            Decoder decoder,
            Finalizer finalizer)
            throws Exception {

        if (sources.isEmpty()) {

            throw new IOException(
                "No firmware files selected."
            );
        }

        if (sources.size() > MAX_ENTRIES) {

            throw new IOException(
                "Too many firmware source files."
            );
        }

        Path parent = null;

        List<Path> inputs = new ArrayList<>();

        Set<Path> unique = new HashSet<>();

        // Validate every selected source before creating
        // any temporary or output directories.

        for (Path source : sources) {

            Path absolute =
                source.toAbsolutePath().normalize();

            if (absolute.getParent() == null) {

                throw new IOException(
                    "Invalid firmware source path."
                );
            }

            Path sourceParent =
                absolute.getParent().toRealPath();

            Path input = sourceParent.resolve(
                absolute.getFileName()
            );

            if (!Files.isRegularFile(
                    input,
                    LinkOption.NOFOLLOW_LINKS)) {

                throw new IOException(
                    "Invalid firmware source: " + input
                );
            }

            if (parent == null) {

                parent = sourceParent;

            } else if (!parent.equals(sourceParent)) {

                throw new IOException(
                    "All firmware files must belong "
                    + "to the same directory."
                );
            }

            if (!unique.add(input)) {

                throw new IOException(
                    "Duplicate firmware source: " + input
                );
            }

            inputs.add(input);
        }

        Path destination =
            parent.resolve("decrypted");

        if (!Files.notExists(
                destination,
                LinkOption.NOFOLLOW_LINKS)) {

            throw new IOException(
                "Decrypted firmware directory already "
                + "exists: " + destination
                + ". Move or rename it before retrying."
            );
        }

        try (Staging staging = new Staging(parent)) {

            Path output = Files.createDirectory(
                staging.root.resolve("output")
            );

            Path work = Files.createDirectory(
                staging.root.resolve("work")
            );

            int index = 0;

            for (Path input : inputs) {

                Path scratch = Files.createDirectory(
                    work.resolve(
                        "component-" + (++index)
                    )
                );

                decoder.decode(
                    input,
                    scratch,
                    output
                );

                validateOutput(output, false);
            }

            finalizer.finish(output);

            validateOutput(output, true);

            // Remove temporary decoded files before
            // publishing the completed firmware.
            deleteTree(work);

            // No replacement of previous firmware.
            Files.move(output, destination);

            return destination;
        }
    }

    private static void validateOutput(
            Path output,
            boolean requireFiles)
            throws IOException {

        if (!Files.isDirectory(
                output,
                LinkOption.NOFOLLOW_LINKS)) {

            throw new IOException(
                "Invalid firmware output directory."
            );
        }

        FirmwareArchivePaths.Plan original =
            new FirmwareArchivePaths.Plan();

        FirmwareArchivePaths.Plan converted =
            new FirmwareArchivePaths.Plan();

        long[] total = {0};

        int[] entries = {0};

        int[] files = {0};

        Files.walkFileTree(
            output,
            new SimpleFileVisitor<Path>() {

                private void register(
                        Path path,
                        boolean directory)
                        throws IOException {

                    if (++entries[0] > MAX_ENTRIES) {

                        throw new IOException(
                            "Firmware output contains "
                            + "too many entries."
                        );
                    }

                    String name = output
                        .relativize(path)
                        .toString()
                        .replace(
                            java.io.File.separatorChar,
                            '/'
                        );

                    if (directory) {
                        name += "/";
                    }

                    original.register(
                        name, directory, false
                    );

                    converted.register(
                        name, directory
                    );
                }

                @Override
                public FileVisitResult preVisitDirectory(
                        Path directory,
                        BasicFileAttributes attributes)
                        throws IOException {

                    if (!directory.equals(output)) {

                        register(directory, true);
                    }

                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(
                        Path file,
                        BasicFileAttributes attributes)
                        throws IOException {

                    if (!attributes.isRegularFile()
                            || attributes.isSymbolicLink()) {

                        throw new IOException(
                            "Unsafe firmware output: "
                            + file
                        );
                    }

                    register(file, false);

                    files[0]++;

                    long size = attributes.size();

                    if (size > MAX_OUTPUT_SIZE - total[0]) {

                        throw new IOException(
                            "Firmware output exceeds "
                            + "extraction limit."
                        );
                    }

                    total[0] += size;

                    return FileVisitResult.CONTINUE;
                }
            }
        );

        if (requireFiles && files[0] == 0) {

            throw new IOException(
                "Decryption produced no firmware files."
            );
        }
    }

    private static void deleteTree(Path root)
            throws IOException {

        if (Files.notExists(
                root,
                LinkOption.NOFOLLOW_LINKS)) {

            return;
        }

        Files.walkFileTree(
            root,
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
                        Path directory,
                        IOException error)
                        throws IOException {

                    if (error != null) {

                        throw error;
                    }

                    Files.delete(directory);

                    return FileVisitResult.CONTINUE;
                }
            }
        );
    }

    private static final class Staging
            implements AutoCloseable {

        private final Path root;

        private Staging(Path parent)
                throws IOException {

            root = Files.createTempDirectory(
                parent,
                "flashtool-decrypt-"
            );
        }

        @Override
        public void close() throws IOException {

            deleteTree(root);
        }
    }
}