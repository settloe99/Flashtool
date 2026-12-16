package org.flashtool.flashsystem;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public final class Yaffs2BuildPropertiesReader {

    private static final int PAGE_SIZE = 2048;
    private static final int SPARE_SIZE = 64;
    private static final int RECORD_SIZE = PAGE_SIZE + SPARE_SIZE;

    private static final int MAX_PROPERTY_SIZE = 256 * 1024;
    private static final long MAX_IMAGE_SIZE = 2L * 1024 * 1024 * 1024;

    private static final byte[] PROPERTY_NAME =
        "build.prop".getBytes(StandardCharsets.US_ASCII);

    private Yaffs2BuildPropertiesReader() {
    }

    public static FirmwareBuildProperties read(Path image)
            throws IOException {

        try (RandomAccessFile input =
                new RandomAccessFile(image.toFile(), "r")) {

            long length = input.length();

            if (length == 0 ||
                    length > MAX_IMAGE_SIZE ||
                    length % RECORD_SIZE != 0) {

                throw new IOException(
                    "Unsupported YAFFS2 image size or layout."
                );
            }

            byte[] record = new byte[RECORD_SIZE];

            ByteBuffer buffer = ByteBuffer.wrap(record)
                .order(ByteOrder.LITTLE_ENDIAN);

            int objectId = -1;
            int propertySize = 0;

            // First pass: identify the root-level build.prop file.
            while (input.getFilePointer() < length) {

                input.readFully(record);

                if (buffer.getInt(0) != 1 ||
                        buffer.getInt(4) != 1 ||
                        !hasPropertyName(record)) {
                    continue;
                }

                int sequence = buffer.getInt(PAGE_SIZE);
                int object = buffer.getInt(PAGE_SIZE + 4);
                int chunk = buffer.getInt(PAGE_SIZE + 8);
                int count = buffer.getInt(PAGE_SIZE + 12);

                if (sequence == -1 ||
                        object <= 0 ||
                        object >= 0x10000000 ||
                        chunk != 0 ||
                        count != 65535) {
                    continue;
                }

                if (objectId != -1) {
                    throw new IOException(
                        "Multiple build.prop headers found."
                    );
                }

                objectId = object;
                propertySize = buffer.getInt(292);
            }

            if (objectId == -1) {
                throw new IOException(
                    "Root-level build.prop was not found."
                );
            }

            if (propertySize <= 0 ||
                    propertySize > MAX_PROPERTY_SIZE) {

                throw new IOException(
                    "Invalid build.prop file size."
                );
            }

            int expectedChunks =
                (propertySize + PAGE_SIZE - 1) / PAGE_SIZE;

            byte[] content = new byte[propertySize];

            boolean[] received =
                new boolean[expectedChunks];

            int headers = 0;

            input.seek(0);

            // Second pass: reconstruct only the requested file.
            while (input.getFilePointer() < length) {

                input.readFully(record);

                int sequence = buffer.getInt(PAGE_SIZE);
                int object = buffer.getInt(PAGE_SIZE + 4);
                int chunk = buffer.getInt(PAGE_SIZE + 8);
                int count = buffer.getInt(PAGE_SIZE + 12);

                if (sequence == -1 || object != objectId) {
                    continue;
                }

                if (chunk == 0) {

                    headers++;

                    if (headers > 1) {
                        throw new IOException(
                            "Duplicate YAFFS2 object header."
                        );
                    }

                    continue;
                }

                if (chunk < 1 || chunk > expectedChunks) {
                    throw new IOException(
                        "Unexpected build.prop data chunk."
                    );
                }

                if (received[chunk - 1]) {
                    throw new IOException(
                        "Duplicate build.prop data chunk."
                    );
                }

                int offset = (chunk - 1) * PAGE_SIZE;

                int required = Math.min(
                    PAGE_SIZE,
                    propertySize - offset
                );

                if (count < required || count > PAGE_SIZE) {
                    throw new IOException(
                        "Invalid build.prop chunk length."
                    );
                }

                System.arraycopy(
                    record, 0,
                    content, offset,
                    required
                );

                received[chunk - 1] = true;
            }

            for (boolean present : received) {

                if (!present) {
                    throw new IOException(
                        "Incomplete build.prop contents."
                    );
                }
            }

            if (headers != 1 || input.length() != length) {
                throw new IOException(
                    "Inconsistent YAFFS2 image."
                );
            }

            return FirmwareBuildProperties.read(
                new ByteArrayInputStream(content)
            );
        }
    }

    private static boolean hasPropertyName(byte[] record) {

        for (int i = 0; i < PROPERTY_NAME.length; i++) {

            if (record[10 + i] != PROPERTY_NAME[i]) {
                return false;
            }
        }

        return record[10 + PROPERTY_NAME.length] == 0;
    }
}