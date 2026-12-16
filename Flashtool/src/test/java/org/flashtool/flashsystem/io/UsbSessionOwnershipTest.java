package org.flashtool.flashsystem.io;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class UsbSessionOwnershipTest {

    @Test
    public void recordsSuccessfulOwnership()
            throws Exception {

        var ownership = new UsbSessionOwnership();
        var token = new Object();

        ownership.open(token, () -> {}, () -> {});

        assertTrue(ownership.owns(token));
        assertFalse(ownership.owns(new Object()));
        assertFalse(ownership.owns(null));
    }

    @Test
    public void rejectsCompetingConnection()
            throws Exception {

        var ownership = new UsbSessionOwnership();

        var first = new Object();
        var second = new Object();

        var opens = new AtomicInteger();
        var closes = new AtomicInteger();

        ownership.open(
            first,
            opens::incrementAndGet,
            closes::incrementAndGet
        );

        try {

            ownership.open(
                second,
                opens::incrementAndGet,
                closes::incrementAndGet
            );

            fail("Expected competing connection rejection.");

        } catch (IOException ex) {

            assertTrue(ownership.owns(first));
            assertFalse(ownership.owns(second));

            assertEquals(opens.get(), 1);
            assertEquals(closes.get(), 0);
        }
    }

    @Test
    public void rejectsClosureByAnotherEngine()
            throws Exception {

        var ownership = new UsbSessionOwnership();

        var first = new Object();
        var second = new Object();

        var closes = new AtomicInteger();

        ownership.open(first, () -> {}, () -> {});

        assertFalse(
            ownership.close(
                second, closes::incrementAndGet
            )
        );

        assertTrue(ownership.owns(first));
        assertEquals(closes.get(), 0);
    }

    @Test
    public void allowsOwnerToClose()
            throws Exception {

        var ownership = new UsbSessionOwnership();
        var token = new Object();

        var closes = new AtomicInteger();

        ownership.open(token, () -> {}, () -> {});

        assertTrue(
            ownership.close(
                token, closes::incrementAndGet
            )
        );

        assertFalse(ownership.owns(token));
        assertEquals(closes.get(), 1);
    }

    @Test
    public void repeatedClosureIsSafe()
            throws Exception {

        var ownership = new UsbSessionOwnership();
        var token = new Object();

        var closes = new AtomicInteger();

        ownership.open(token, () -> {}, () -> {});

        ownership.close(token, closes::incrementAndGet);

        assertFalse(
            ownership.close(
                token, closes::incrementAndGet
            )
        );

        assertEquals(closes.get(), 1);
    }

    @Test
    public void failedOpeningReleasesOwnership()
            throws Exception {

        var ownership = new UsbSessionOwnership();
        var token = new Object();

        var closes = new AtomicInteger();

        try {

            ownership.open(
                token,
                () -> {
                    throw new IOException("Open failed");
                },
                closes::incrementAndGet
            );

            fail("Expected opening failure.");

        } catch (IOException ex) {

            assertFalse(ownership.owns(token));
            assertEquals(closes.get(), 1);
        }

        var replacement = new Object();

        ownership.open(
            replacement, () -> {}, () -> {}
        );

        assertTrue(ownership.owns(replacement));
    }

    @Test
    public void staleTokenCannotCloseNewSession()
            throws Exception {

        var ownership = new UsbSessionOwnership();

        var first = new Object();
        var second = new Object();

        var closes = new AtomicInteger();

        ownership.open(first, () -> {}, () -> {});

        ownership.close(first, closes::incrementAndGet);

        ownership.open(second, () -> {}, () -> {});

        assertFalse(
            ownership.close(
                first, closes::incrementAndGet
            )
        );

        assertTrue(ownership.owns(second));
        assertEquals(closes.get(), 1);
    }

    @Test
    public void clearsOwnershipAfterCleanupFailure()
            throws Exception {

        var ownership = new UsbSessionOwnership();
        var token = new Object();

        ownership.open(token, () -> {}, () -> {});

        try {

            ownership.close(token, () -> {

                throw new IllegalStateException(
                    "Cleanup failed"
                );
            });

            fail("Expected cleanup failure.");

        } catch (IllegalStateException ex) {

            assertFalse(ownership.owns(token));
        }
    }

    @Test
    public void preservesOpeningAndCleanupFailures()
            throws Exception {

        var ownership = new UsbSessionOwnership();
        var token = new Object();

        try {

            ownership.open(
                token,
                () -> {
                    throw new IOException("Open failed");
                },
                () -> {
                    throw new IllegalStateException(
                        "Cleanup failed"
                    );
                }
            );

            fail("Expected opening failure.");

        } catch (IOException ex) {

            assertEquals(ex.getSuppressed().length, 1);
            assertFalse(ownership.owns(token));
        }
    }
}