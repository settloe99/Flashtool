package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.jar.JarFile;

public final class SecureZipExtractor {

    private SecureZipExtractor() {
    }

    public static void extractNewDirectory(
            Path source,
            Path destination)
            throws IOException {

        Path archivePath = source
            .toAbsolutePath()
            .normalize();

        if (!Files.isRegularFile(
                archivePath,
                LinkOption.NOFOLLOW_LINKS)) {

            throw new IOException(
                "ZIP source is not a regular file."
            );
        }

        Path requested = destination
            .toAbsolutePath()
            .normalize();

        if (requested.getParent() == null) {

            throw new IOException(
                "Invalid ZIP extraction destination."
            );
        }

        Path parent = requested.getParent()
            .toRealPath();

        Path target = parent.resolve(
            requested.getFileName()
        );

        if (!Files.notExists(
                target,
                LinkOption.NOFOLLOW_LINKS)) {

            throw new IOException(
                "ZIP destination already exists: "
                    + target
            );
        }

        try (
            JarFile archive =
                new JarFile(archivePath.toFile());

            var workspace =
                FirmwarePreparationWorkspace
                    .createForDownload(archive, parent)
        ) {

            workspace.extractAll();

            // Publish the completed directory without
            // replacing an existing destination.
            Files.move(
                workspace.directory(),
                target
            );
        }
    }
}