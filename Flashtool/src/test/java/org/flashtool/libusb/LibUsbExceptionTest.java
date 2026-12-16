package org.flashtool.libusb;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class LibUsbExceptionTest {

    @Test
    public void preservesTimeoutCode() {

        var exception =
            new LibUsbException("Timeout", -7);

        assertTrue(exception.getErrorCode().isPresent());
        assertEquals(
            exception.getErrorCode().getAsInt(), -7
        );
    }

    @Test
    public void preservesDisconnectionCode() {

        var exception =
            new LibUsbException("No device", -4);

        assertEquals(
            exception.getErrorCode().getAsInt(), -4
        );
    }

    @Test
    public void preservesUnknownErrorCode() {

        var exception =
            new LibUsbException("Other error", -99);

        assertEquals(
            exception.getErrorCode().getAsInt(), -99
        );
    }

    @Test
    public void supportsOriginalConstructor() {

        var exception =
            new LibUsbException("Legacy exception");

        assertFalse(exception.getErrorCode().isPresent());
    }

    @Test
    public void preservesOriginalCause() {

        var cause = new IllegalStateException("Failure");

        var exception =
            new LibUsbException("USB error", cause);

        assertSame(exception.getCause(), cause);
        assertFalse(exception.getErrorCode().isPresent());
    }

    @Test
    public void preservesCodeAndCause() {

        var cause = new IllegalStateException("Failure");

        var exception =
            new LibUsbException("USB error", -4, cause);

        assertSame(exception.getCause(), cause);

        assertEquals(
            exception.getErrorCode().getAsInt(), -4
        );
    }
}