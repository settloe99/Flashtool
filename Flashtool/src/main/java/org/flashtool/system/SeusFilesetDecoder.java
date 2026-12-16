package org.flashtool.system;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.GeneralSecurityException;
import java.util.zip.GZIPInputStream;

public final class SeusFilesetDecoder {

    public enum Format {
        GZIP,
        AES_GZIP,
        RC4_GZIP,
        RAW
    }

    private SeusFilesetDecoder() {
    }

    public static Format decode(
            Path source,
            Path destination,
            long maxOutputBytes)
            throws IOException, GeneralSecurityException {

        if (maxOutputBytes <= 0) {

            throw new IOException(
                "Decryption budget exhausted."
            );
        }

        if (!Files.isRegularFile(
                source,
                LinkOption.NOFOLLOW_LINKS)) {

            throw new IOException(
                "Source is not a regular file: " + source
            );
        }

        OutputStream output = Files.newOutputStream(
            destination,
            StandardOpenOption.CREATE_NEW,
            StandardOpenOption.WRITE,
            LinkOption.NOFOLLOW_LINKS
        );

        try (output) {

            for (Format format : new Format[] {
                    Format.GZIP,
                    Format.AES_GZIP,
                    Format.RC4_GZIP
                }) {

                if (tryGzip(
                        source,
                        output,
                        format,
                        maxOutputBytes)) {

                    return format;
                }
            }

            try (InputStream input =
                    Files.newInputStream(
                        source,
                        LinkOption.NOFOLLOW_LINKS
                    )) {

                copyBounded(
                    input,
                    output,
                    maxOutputBytes
                );
            }

            return Format.RAW;

        } catch (
                IOException
                | GeneralSecurityException
                | RuntimeException failure) {

            try {

                Files.deleteIfExists(destination);

            } catch (IOException cleanupFailure) {

                failure.addSuppressed(cleanupFailure);
            }

            throw failure;
        }
    }

    private static boolean tryGzip(
            Path source,
            OutputStream output,
            Format format,
            long maxOutputBytes)
            throws IOException, GeneralSecurityException {

        try (
            InputStream raw = Files.newInputStream(
                source,
                LinkOption.NOFOLLOW_LINKS
            );

            InputStream decoded = wrap(raw, format);

            PushbackInputStream probe =
                new PushbackInputStream(decoded, 2)
        ) {

            int first = probe.read();
            int second = probe.read();

            // GZIP magic bytes.
            if (first != 0x1F || second != 0x8B) {

                return false;
            }

            probe.unread(second);
            probe.unread(first);

            // Once GZIP is recognised, any subsequent
            // failure must abort rather than fall back.
            try (GZIPInputStream gzip =
                    new GZIPInputStream(probe)) {

                copyBounded(
                    gzip,
                    output,
                    maxOutputBytes
                );
            }

            return true;
        }
    }

    private static InputStream wrap(
            InputStream input,
            Format format)
            throws IOException, GeneralSecurityException {

        switch (format) {

            case AES_GZIP:
                return new AESInputStream(input);

            case RC4_GZIP:
                return new RC4InputStream(input);

            default:
                return input;
        }
    }

    private static void copyBounded(
            InputStream input,
            OutputStream output,
            long maximum)
            throws IOException {

        byte[] buffer = new byte[65536];

        long total = 0;

        int count;

        while ((count = input.read(buffer)) != -1) {

            if (count > maximum - total) {

                throw new IOException(
                    "Decoded fileset exceeds "
                    + "permitted extraction size."
                );
            }

            output.write(buffer, 0, count);

            total += count;
        }

        if (total == 0) {

            throw new IOException(
                "Decoded fileset is empty."
            );
        }
    }
}