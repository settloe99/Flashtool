package org.flashtool.flashsystem;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;

public final class LegacySinInspectionGuard {

    private static final long MAX_INPUT_SIZE =
        1024L * 1024 * 1024;

    private static final long MAX_OUTPUT_SIZE =
        2L * 1024 * 1024 * 1024;

    private static final int MAX_HEADER_SIZE =
        1024 * 1024;

    private static final int MAX_BLOCK_SIZE =
        16 * 1024 * 1024;

    private LegacySinInspectionGuard() {
    }

    public static long validate(Path image)
            throws IOException {

        try (RandomAccessFile input =
                new RandomAccessFile(image.toFile(), "r")) {

            long fileSize = input.length();

            require(
                fileSize >= 15 && fileSize <= MAX_INPUT_SIZE,
                "Unsupported SIN input size."
            );

            int version = input.readUnsignedByte();

            require(
                version == 1,
                "Only legacy SIN version 1 is supported."
            );

            // Skip the multipleHeaders field.
            input.readUnsignedByte();

            int headerLength = input.readInt();
            int payloadType = input.readUnsignedByte();

            require(
                headerLength >= 15
                    && headerLength <= MAX_HEADER_SIZE
                    && headerLength < fileSize,
                "Invalid SIN header length."
            );

            require(
                payloadType == 0x0A,
                "Unsupported legacy SIN payload type."
            );

            input.seek(11);

            int hashLength = input.readInt();
            long hashEnd = 15L + hashLength;

            require(
                hashLength > 0
                    && hashEnd + 4 <= headerLength,
                "Invalid SIN hash table length."
            );

            int blockCount = 0;
            int secondBlockLength = 0;
            int spare = 0;

            long totalData = 0;
            long maximumEnd = 0;

            while (input.getFilePointer() < hashEnd) {

                require(
                    hashEnd - input.getFilePointer() >= 9,
                    "Incomplete SIN block descriptor."
                );

                int offset = input.readInt();
                int length = input.readInt();
                int digestLength = input.readUnsignedByte();

                require(
                    offset >= 0,
                    "Negative SIN block offset."
                );

                require(
                    length > 0 && length <= MAX_BLOCK_SIZE,
                    "Invalid SIN block length."
                );

                require(
                    digestLength == 20 || digestLength == 32,
                    "Unsupported SIN block checksum."
                );

                require(
                    input.getFilePointer() + digestLength
                        <= hashEnd,
                    "Incomplete SIN block checksum."
                );

                input.skipBytes(digestLength);

                if (blockCount == 0) {

                    require(
                        offset == 0 && length == 16,
                        "Unsupported SIN partition header."
                    );
                }

                if (blockCount == 1) {

                    secondBlockLength = length;
                    spare = length % 131072;
                }

                long adjustedOffset = offset;

                if (blockCount >= 1) {
                    adjustedOffset +=
                        (long) spare * (blockCount - 1);
                }

                require(
                    adjustedOffset <= Integer.MAX_VALUE,
                    "SIN block offset overflow."
                );

                long end = adjustedOffset + length;

                require(
                    end <= MAX_OUTPUT_SIZE,
                    "SIN block exceeds output size limit."
                );

                maximumEnd = Math.max(maximumEnd, end);

                totalData += length;

                require(
                    totalData <= fileSize - headerLength,
                    "SIN blocks exceed available input data."
                );

                blockCount++;
            }

            require(
                blockCount >= 2,
                "Insufficient SIN data blocks."
            );

            require(
                totalData == fileSize - headerLength,
                "SIN contains unaccounted payload bytes."
            );

            int certificateLength = input.readInt();

            require(
                certificateLength >= 0,
                "Invalid SIN certificate length."
            );

            long certificateEnd =
                input.getFilePointer() + certificateLength;

            require(
                certificateEnd == headerLength
                    && certificateEnd + 16 <= fileSize,
                "Invalid SIN certificate or partition data."
            );

            // PartitionInfo contains four little-endian integers.
            // The fourth field specifies the partition block count.
            input.seek(certificateEnd + 12);

            int partitionBlocks =
                Integer.reverseBytes(input.readInt());

            require(
                partitionBlocks > 0,
                "Invalid SIN partition block count."
            );

            long outputSize =
                (long) partitionBlocks * secondBlockLength;

            require(
                outputSize > 0
                    && outputSize <= MAX_OUTPUT_SIZE,
                "SIN output exceeds inspection size limit."
            );

            require(
                maximumEnd <= outputSize,
                "SIN block extends beyond declared image size."
            );

            return outputSize;
        }
    }

    private static void require(
            boolean condition, String message)
            throws IOException {

        if (!condition) {
            throw new IOException(message);
        }
    }
}