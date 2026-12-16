package org.flashtool.flashsystem;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

final class SeusRawSinInspector {

    private static final int MAX_HEADER_SIZE =
        1024 * 1024;

    private SeusRawSinInspector() {
    }

    static String recognise(Path source)
            throws IOException {

        require(
            Files.isRegularFile(
                source,
                LinkOption.NOFOLLOW_LINKS
            ),
            "SIN source is not a regular file."
        );

        long fileSize = Files.size(source);

        try (
            var buffered = new BufferedInputStream(
                Files.newInputStream(
                    source,
                    LinkOption.NOFOLLOW_LINKS
                )
            );

            var input = new DataInputStream(buffered)
        ) {

            buffered.mark(MAX_HEADER_SIZE + 1);

            byte[] prefix = input.readNBytes(15);

            require(
                prefix.length == 15,
                "Incomplete SIN header."
            );

            require(
                prefix[0] == 1,
                "Unsupported standalone SIN version."
            );

            ByteBuffer header =
                ByteBuffer.wrap(prefix);

            int headerLength = header.getInt(2);
            int hashLength = header.getInt(11);

            require(
                headerLength >= 19
                    && headerLength <= MAX_HEADER_SIZE
                    && headerLength < fileSize,
                "Invalid SIN header length."
            );

            require(
                hashLength > 0
                    && 19L + hashLength <= headerLength,
                "Invalid SIN hash table length."
            );

            input.skipNBytes(hashLength);

            int certificateLength = input.readInt();

            require(
                certificateLength > 0
                    && 19L + hashLength
                        + certificateLength == headerLength,
                "Invalid SIN certificate length."
            );

            byte[] certificate =
                input.readNBytes(certificateLength);

            require(
                certificate.length == certificateLength,
                "Incomplete SIN certificate region."
            );

            String metadata = new String(
                certificate,
                StandardCharsets.ISO_8859_1
            );

            boolean loader =
                metadata.contains("S1_Loader");

            boolean boot =
                metadata.contains("S1_Boot");

            require(
                loader != boot,
                "Unknown or ambiguous standalone SIN type."
            );

            buffered.reset();

            SinIntegrityInspector.inspect(
                input,
                fileSize
            );

            return loader ? "loader.sin" : "boot.sin";
        }
    }

    private static void require(
            boolean condition,
            String message) throws IOException {

        if (!condition) {
            throw new IOException(message);
        }
    }
}