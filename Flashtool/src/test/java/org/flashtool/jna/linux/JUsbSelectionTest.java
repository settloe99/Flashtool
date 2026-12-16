package org.flashtool.jna.linux;

import java.util.List;

import org.flashtool.libusb.LibUsbException;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class JUsbSelectionTest {

    @Test
    public void selectsMatchingS1Device()
            throws Exception {

        assertEquals(
            JUsb.selectUniqueProduct(
                List.of("adde"), "ADDE"
            ),
            0
        );
    }

    @Test
    public void selectsMatchingCommandDevice()
            throws Exception {

        assertEquals(
            JUsb.selectUniqueProduct(
                List.of("b00b"), "B00B"
            ),
            0
        );
    }

    @Test
    public void ignoresNonMatchingDevices()
            throws Exception {

        assertEquals(
            JUsb.selectUniqueProduct(
                List.of("1234", "adde", "5678"),
                "ADDE"
            ),
            1
        );
    }

    @Test
    public void distinguishesDifferentProtocols()
            throws Exception {

        assertEquals(
            JUsb.selectUniqueProduct(
                List.of("adde", "b00b"), "B00B"
            ),
            1
        );
    }

    @Test(expectedExceptions = LibUsbException.class)
    public void rejectsMissingDevice()
            throws Exception {

        JUsb.selectUniqueProduct(
            List.of(), "ADDE"
        );
    }

    @Test(expectedExceptions = LibUsbException.class)
    public void rejectsWrongProduct()
            throws Exception {

        JUsb.selectUniqueProduct(
            List.of("b00b"), "ADDE"
        );
    }

    @Test(expectedExceptions = LibUsbException.class)
    public void rejectsMultipleMatchingDevices()
            throws Exception {

        JUsb.selectUniqueProduct(
            List.of("adde", "ADDE"), "ADDE"
        );
    }

    @Test(expectedExceptions = LibUsbException.class)
    public void rejectsMissingExpectedProduct()
            throws Exception {

        JUsb.selectUniqueProduct(
            List.of("adde"), null
        );
    }

    @Test(expectedExceptions = LibUsbException.class)
    public void rejectsBlankExpectedProduct()
            throws Exception {

        JUsb.selectUniqueProduct(
            List.of("adde"), ""
        );
    }
}