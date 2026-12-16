package org.flashtool.flashsystem.io;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import org.flashtool.libusb.LibUsbException;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class USBFlashReadPolicyTest {

    @Test
    public void acceptsImmediateResponse()
            throws Exception {

        byte[] expected = {1, 2, 3};

        byte[] result = USBFlash.readReplyChunk(
            () -> expected
        );

        assertEquals(result, expected);
    }

    @Test
    public void acceptsResponseAfterTimeout()
            throws Exception {

        AtomicInteger attempts = new AtomicInteger();

        byte[] result = USBFlash.readReplyChunk(() -> {

            if (attempts.incrementAndGet() == 1) {
                throw new LibUsbException("Timeout", -7);
            }

            return new byte[] {1, 2, 3};
        });

        assertEquals(attempts.get(), 2);
        assertEquals(result, new byte[] {1, 2, 3});
    }

    @Test
    public void acceptsResponseAfterEmptyRead()
            throws Exception {

        AtomicInteger attempts = new AtomicInteger();

        byte[] result = USBFlash.readReplyChunk(() -> {

            if (attempts.incrementAndGet() == 1) {
                return new byte[0];
            }

            return new byte[] {1};
        });

        assertEquals(attempts.get(), 2);
        assertEquals(result, new byte[] {1});
    }

    @Test
    public void abortsImmediatelyAfterDisconnection()
            throws Exception {

        AtomicInteger attempts = new AtomicInteger();

        try {

            USBFlash.readReplyChunk(() -> {

                attempts.incrementAndGet();

                throw new LibUsbException(
                    "No device", -4
                );
            });

            fail("Expected disconnection failure.");

        } catch (IOException ex) {

            assertEquals(attempts.get(), 1);

            assertTrue(
                ex.getCause() instanceof LibUsbException
            );
        }
    }

    @Test
    public void limitsTimeoutRetries()
            throws Exception {

        AtomicInteger attempts = new AtomicInteger();

        try {

            USBFlash.readReplyChunk(() -> {

                attempts.incrementAndGet();

                throw new LibUsbException(
                    "Timeout", -7
                );
            });

            fail("Expected timeout failure.");

        } catch (IOException ex) {

            assertEquals(
                attempts.get(),
                USBFlash.MAX_EMPTY_READ_ATTEMPTS
            );
        }
    }

    @Test
    public void limitsEmptyResponses()
            throws Exception {

        AtomicInteger attempts = new AtomicInteger();

        try {

            USBFlash.readReplyChunk(() -> {

                attempts.incrementAndGet();

                return new byte[0];
            });

            fail("Expected empty response failure.");

        } catch (IOException ex) {

            assertEquals(
                attempts.get(),
                USBFlash.MAX_EMPTY_READ_ATTEMPTS
            );
        }
    }

    @Test
    public void rejectsUnclassifiedUsbErrors()
            throws Exception {

        AtomicInteger attempts = new AtomicInteger();

        try {

            USBFlash.readReplyChunk(() -> {

                attempts.incrementAndGet();

                throw new LibUsbException(
                    "Unknown USB failure"
                );
            });

            fail("Expected USB failure.");

        } catch (IOException ex) {

            assertEquals(attempts.get(), 1);
        }
    }
}