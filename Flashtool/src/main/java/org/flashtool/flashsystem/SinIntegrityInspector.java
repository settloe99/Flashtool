package org.flashtool.flashsystem;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class SinIntegrityInspector {

    private static final int MAX_HEADER_SIZE = 1024 * 1024;
    private static final int MAX_BLOCK_SIZE = 16 * 1024 * 1024;
    private static final long MAX_INPUT_SIZE = 1024L * 1024 * 1024;

    private SinIntegrityInspector() {
    }

    public record IntegrityResult(
        int blocksVerified,
        long bytesVerified,
        int sha1Blocks,
        int sha256Blocks
    ) {
    }

    public static IntegrityResult inspect(
            InputStream source, long fileSize)
            throws IOException {

        require(
            fileSize >= 19 && fileSize <= MAX_INPUT_SIZE,
            "Unsupported SIN input size."
        );

        DataInputStream input = new DataInputStream(source);

        byte[] prefix = input.readNBytes(15);

        require(
            prefix.length == 15,
            "Incomplete SIN header."
        );

        require(
            prefix[0] == 1,
            "Unsupported SIN version."
        );

        ByteBuffer header = ByteBuffer.wrap(prefix);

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
            "Invalid or missing SIN hash table."
        );

        byte[] hashTable = input.readNBytes(hashLength);

        require(
            hashTable.length == hashLength,
            "Incomplete SIN hash table."
        );

        input.skipNBytes(
            headerLength - 15L - hashLength
        );

        ByteBuffer blocks = ByteBuffer.wrap(hashTable);

        byte[] buffer = new byte[64 * 1024];

        long verifiedBytes = 0;

        int verifiedBlocks = 0;
        int sha1Blocks = 0;
        int sha256Blocks = 0;

        while (blocks.hasRemaining()) {

            require(
                blocks.remaining() >= 9,
                "Incomplete SIN block descriptor."
            );

            // Destination offset is not needed for
            // sequential payload checksum verification.
            blocks.getInt();

            int length = blocks.getInt();

            int digestLength =
                Byte.toUnsignedInt(blocks.get());

            require(
                length > 0 && length <= MAX_BLOCK_SIZE,
                "Invalid SIN block length."
            );

            require(
                digestLength == 20 || digestLength == 32,
                "Unsupported SIN block digest."
            );

            require(
                blocks.remaining() >= digestLength,
                "Incomplete SIN block digest."
            );

            require(
                verifiedBytes + length
                    <= fileSize - headerLength,
                "SIN blocks exceed available payload."
            );

            byte[] expected = new byte[digestLength];

            blocks.get(expected);

            MessageDigest digest = createDigest(
                digestLength == 20 ? "SHA-1" : "SHA-256"
            );

            int remaining = length;

            while (remaining > 0) {

                int count = Math.min(
                    remaining, buffer.length
                );

                input.readFully(buffer, 0, count);

                digest.update(buffer, 0, count);

                remaining -= count;
            }

            require(
                MessageDigest.isEqual(
                    expected, digest.digest()
                ),
                "SIN checksum mismatch in block "
                    + (verifiedBlocks + 1) + "."
            );

            verifiedBytes += length;
            verifiedBlocks++;

            if (digestLength == 20) {
                sha1Blocks++;
            } else {
                sha256Blocks++;
            }
        }

        require(
            verifiedBlocks > 0,
            "No SIN data blocks verified."
        );

        require(
            verifiedBytes == fileSize - headerLength,
            "SIN contains unverified payload bytes."
        );

        require(
            input.read() == -1,
            "Unexpected trailing SIN data."
        );

        return new IntegrityResult(
            verifiedBlocks,
            verifiedBytes,
            sha1Blocks,
            sha256Blocks
        );
    }

    private static MessageDigest createDigest(
            String algorithm) throws IOException {

        try {

            return MessageDigest.getInstance(algorithm);

        } catch (NoSuchAlgorithmException ex) {

            throw new IOException(
                "Unsupported digest algorithm.", ex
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