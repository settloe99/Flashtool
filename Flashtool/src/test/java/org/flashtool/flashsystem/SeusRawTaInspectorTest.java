package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class SeusRawTaInspectorTest {

    private String recognise(byte[] content)
            throws Exception {

        Path source = Files.createTempFile(
            "seus-raw-ta-", ".ta"
        );

        try {

            Files.write(source, content);

            try {

                return SeusRawTaInspector
                    .recognise(source);

            } finally {

                assertEquals(
                    Files.readAllBytes(source),
                    content,
                    "Original TA file was modified."
                );
            }

        } finally {

            Files.deleteIfExists(source);
        }
    }

    private String recognise(String content)
            throws Exception {

        return recognise(
            content.getBytes(
                StandardCharsets.US_ASCII
            )
        );
    }

    private void expectRejection(String content)
            throws Exception {

        expectRejection(
            content.getBytes(
                StandardCharsets.US_ASCII
            )
        );
    }

    private void expectRejection(byte[] content)
            throws Exception {

        try {

            recognise(content);

            fail("Invalid TA file was accepted.");

        } catch (IOException expected) {
            // Expected rejection.
        }
    }

    @Test
    public void recognisesPartitionOne()
            throws Exception {

        assertEquals(
            recognise(
                "01\n"
                + "00000001 0001 AB\n"
            ),
            "preset.ta"
        );
    }

    @Test
    public void recognisesPartitionTwo()
            throws Exception {

        assertEquals(
            recognise(
                "// Example TA file\r\n"
                + "02\r\n"
                + "00000001 0002 AB CD\r\n"
            ),
            "preset.ta"
        );
    }

    @Test
    public void recognisesContinuationData()
            throws Exception {

        assertEquals(
            recognise(
                "01\n"
                + "00000001 0004 AB CD\n"
                + " EF 12\n"
            ),
            "preset.ta"
        );
    }

    @Test
    public void rejectsEmptyPartition()
            throws Exception {

        expectRejection("01\n");
    }

    @Test
    public void rejectsEmptyFile()
            throws Exception {

        expectRejection("");
    }

    @Test
    public void rejectsUnsupportedPartition()
            throws Exception {

        expectRejection(
            "03\n"
            + "00000001 0001 AB\n"
        );
    }

    @Test
    public void rejectsZeroUnit()
            throws Exception {

        expectRejection(
            "01\n"
            + "00000000 0000\n"
        );
    }

    @Test
    public void rejectsTruncatedUnit()
            throws Exception {

        expectRejection(
            "01\n"
            + "00000001 0004 AB CD\n"
        );
    }

    @Test
    public void rejectsExcessUnitData()
            throws Exception {

        expectRejection(
            "01\n"
            + "00000001 0001 AB CD\n"
        );
    }

    @Test
    public void rejectsInvalidUnitSize()
            throws Exception {

        expectRejection(
            "01\n"
            + "00000001 FFFFFFFF AB\n"
        );
    }

    @Test
    public void rejectsBinaryData()
            throws Exception {

        expectRejection(
            new byte[] {0, 1, 2, 3, 4}
        );
    }

    @Test
    public void rejectsOversizedFile()
            throws Exception {

        expectRejection(
            new byte[
                SeusRawTaInspector.MAX_FILE_BYTES + 1
            ]
        );
    }

    @Test
    public void rejectsOversizedLine()
            throws Exception {

        expectRejection(
            "//" + "A".repeat(
                SeusRawTaInspector.MAX_LINE_BYTES
            )
            + "\n01\n"
            + "00000001 0001 AB\n"
        );
    }

    @Test
    public void rejectsExcessiveUnitCount()
            throws Exception {

        StringBuilder content =
            new StringBuilder("01\n");

        for (int i = 1;
                i <= SeusRawTaInspector.MAX_UNITS + 1;
                i++) {

            content.append(
                String.format(
                    "%08X 0001 AB\n", i
                )
            );
        }

        expectRejection(content.toString());
    }
}