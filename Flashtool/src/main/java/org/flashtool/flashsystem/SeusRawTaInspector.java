package org.flashtool.flashsystem;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import org.flashtool.parsers.ta.TAFileParser;
import org.flashtool.parsers.ta.TAFileParseException;

final class SeusRawTaInspector {

    static final int MAX_FILE_BYTES = 1024 * 1024;

    static final int MAX_LINE_BYTES = 512;

    static final int MAX_UNITS = 4096;

    private SeusRawTaInspector() {
    }

    static String recognise(Path source)
            throws IOException {

        require(
            Files.isRegularFile(
                source,
                LinkOption.NOFOLLOW_LINKS
            ),
            "TA source is not a regular file."
        );

        require(
            Files.size(source) <= MAX_FILE_BYTES,
            "TA file exceeds permitted size."
        );

        byte[] content;

        try (var input = Files.newInputStream(
                source,
                LinkOption.NOFOLLOW_LINKS)) {

            content = input.readNBytes(
                MAX_FILE_BYTES + 1
            );
        }

        require(
            content.length > 0
                && content.length <= MAX_FILE_BYTES,
            "Invalid TA file size."
        );

        validateText(content);

        try {

            TAFileParser parser = new TAFileParser(
                new ByteArrayInputStream(content)
            );

            require(
                parser.getPartition() == 1
                    || parser.getPartition() == 2,
                "Unsupported TA partition."
            );

            require(
                !parser.entries().isEmpty(),
                "TA file contains no units."
            );

            require(
                parser.entries().size() <= MAX_UNITS,
                "TA file contains too many units."
            );

            return "preset.ta";

        } catch (
                TAFileParseException
                | NumberFormatException ex) {

            throw new IOException(
                "Invalid TA file structure.", ex
            );
        }
    }

    private static void validateText(byte[] content)
            throws IOException {

        int lineLength = 0;

        for (byte value : content) {

            int character = value & 0xFF;

            if (character == '\r'
                    || character == '\n') {

                lineLength = 0;
                continue;
            }

            require(
                character == '\t'
                    || (character >= 32
                        && character <= 126),
                "TA file contains non-ASCII data."
            );

            lineLength++;

            require(
                lineLength <= MAX_LINE_BYTES,
                "TA file contains an oversized line."
            );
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