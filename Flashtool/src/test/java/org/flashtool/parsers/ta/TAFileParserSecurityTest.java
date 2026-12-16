package org.flashtool.parsers.ta;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class TAFileParserSecurityTest {

    private static class TrackingInputStream
            extends ByteArrayInputStream {

        private boolean closed;

        TrackingInputStream(String text) {

            super(text.getBytes(
                StandardCharsets.US_ASCII
            ));
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    @Test
    public void parsesValidUnitAndClosesStream()
            throws Exception {

        TrackingInputStream input =
            new TrackingInputStream(
                "01\n"
                + "00000001 0001 AB\n"
            );

        TAFileParser parser = new TAFileParser(input);

        assertEquals(parser.getPartition(), 1);
        assertEquals(parser.entries().size(), 1);
        assertTrue(input.closed);
    }

    @Test
    public void rejectsZeroUnitIdentifier()
            throws Exception {

        TrackingInputStream input =
            new TrackingInputStream(
                "01\n"
                + "00000000 0000\n"
                + "00000001 0001 AB\n"
            );

        try {

            new TAFileParser(input);

            fail("Zero unit identifier was accepted.");

        } catch (TAFileParseException expected) {

            assertTrue(
                expected.getMessage().contains("zero")
            );
        }

        assertTrue(input.closed);
    }

    @Test
    public void rejectsZeroUnitAfterValidUnit()
            throws Exception {

        TrackingInputStream input =
            new TrackingInputStream(
                "01\n"
                + "00000001 0001 AB\n"
                + "00000000 0000\n"
                + "00000002 0001 CD\n"
            );

        try {

            new TAFileParser(input);

            fail("Partial TA file was accepted.");

        } catch (TAFileParseException expected) {

            assertTrue(
                expected.getMessage().contains("zero")
            );
        }

        assertTrue(input.closed);
    }

    @Test
    public void closesStreamAfterInvalidPartition()
            throws Exception {

        TrackingInputStream input =
            new TrackingInputStream("FF\n");

        try {

            new TAFileParser(input);

            fail("Invalid partition was accepted.");

        } catch (TAFileParseException expected) {
            // Expected rejection.
        }

        assertTrue(input.closed);
    }
}