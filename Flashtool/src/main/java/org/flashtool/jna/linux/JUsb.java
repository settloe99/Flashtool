package org.flashtool.jna.linux;

import java.util.ArrayList;
import java.util.List;

import org.flashtool.libusb.LibUsbException;
import org.flashtool.libusb.UsbDevList;
import org.flashtool.libusb.UsbDevice;
import org.flashtool.libusb.UsbSystem;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class JUsb {

    private static UsbSystem us = null;

    // Exclusively retained for the flashing connection.
    private static UsbDevice activeDevice = null;

    // Detection metadata only.
    private static String VendorId = "";
    private static String DeviceId = "";
    private static String Serial = "";

    public static synchronized void init()
            throws LibUsbException {

        if (us == null) {
            us = new UsbSystem();
        }
    }

    public static synchronized String getVersion() {

        return us == null
            ? ""
            : "libusb version " + us.getVersion();
    }

    private static void clearDetection() {

        VendorId = "";
        DeviceId = "";
        Serial = "";
    }

    public static synchronized void fillDevice(
            boolean readSerial) {

        // Never open or replace the active flashing device
        // as part of background detection.
        if (activeDevice != null) {
            return;
        }

        clearDetection();

        if (us == null) {
            return;
        }

        UsbDevList devices = null;

        try {

            devices = us.getDevices("0fce");

            if (devices.size() != 1) {

                if (devices.size() > 1) {

                    log.debug(
                        "Multiple Sony USB devices detected."
                    );
                }

                return;
            }

            UsbDevice device = devices.get(0);

            VendorId = device.getVendor().toUpperCase(
                java.util.Locale.ROOT
            );

            DeviceId = device.getProduct().toUpperCase(
                java.util.Locale.ROOT
            );

            if (readSerial) {

                device.open();

                Serial = device.getSerial();
            }

        } catch (Exception e) {

            clearDetection();

            log.debug("USB device detection failed", e);

        } finally {

            if (devices != null) {
                devices.destroyDevices();
            }
        }
    }

    public static synchronized String getVendorId() {

        return VendorId;
    }

    public static synchronized String getProductId() {

        return DeviceId;
    }

    public static synchronized String getSerial() {

        return Serial;
    }

    static int selectUniqueProduct(
            List<String> products,
            String expectedPid)
            throws LibUsbException {

        if (expectedPid == null || expectedPid.isBlank()) {

            throw new LibUsbException(
                "Expected USB product identifier is missing."
            );
        }

        int selected = -1;

        for (int i = 0; i < products.size(); i++) {

            if (expectedPid.equalsIgnoreCase(
                    products.get(i))) {

                if (selected != -1) {

                    throw new LibUsbException(
                        "Multiple matching Sony USB devices. "
                        + "Disconnect the additional devices."
                    );
                }

                selected = i;
            }
        }

        if (selected == -1) {

            throw new LibUsbException(
                "No Sony USB device matches product "
                + expectedPid
            );
        }

        return selected;
    }

    public static synchronized void open(String pid)
            throws Exception {

        if (activeDevice != null) {

            throw new LibUsbException(
                "A USB flashing connection is already open."
            );
        }

        if (us == null) {

            throw new LibUsbException(
                "USB system has not been initialised."
            );
        }

        UsbDevList devices = us.getDevices("0fce");

        UsbDevice selected = null;

        try {

            List<String> products = new ArrayList<>();

            for (int i = 0; i < devices.size(); i++) {

                products.add(
                    devices.get(i).getProduct()
                );
            }

            int index = selectUniqueProduct(
                products, pid
            );

            // Transfer ownership out of the temporary list.
            selected = devices.take(index);

            selected.openAndClaim(0);

            activeDevice = selected;

            selected = null;

        } finally {

            if (selected != null) {

                try {

                    selected.destroy();

                } catch (Exception e) {

                    log.warn(
                        "Unable to release failed USB connection",
                        e
                    );
                }
            }

            devices.destroyDevices();
        }
    }

    private static UsbDevice requireActiveDevice()
            throws LibUsbException {

        if (activeDevice == null) {

            throw new LibUsbException(
                "No active USB flashing connection."
            );
        }

        return activeDevice;
    }

    public static synchronized void writeBytes(
            byte[] data) throws LibUsbException {

        requireActiveDevice().bulkWrite(data);
    }

    public static synchronized byte[] readBytes()
            throws LibUsbException {

        return readBytes(0x1000);
    }

    public static synchronized byte[] readBytes(int count)
            throws LibUsbException {

        return requireActiveDevice().bulkRead(count);
    }

    public static synchronized byte[] readBytes(
            int count, int timeout)
            throws LibUsbException {

        return readBytes(count);
    }

    public static synchronized void close() {

        UsbDevice device = activeDevice;

        activeDevice = null;

        if (device != null) {

            try {

                device.destroy();

            } catch (Exception e) {

                log.warn(
                    "Unable to release active USB device",
                    e
                );
            }
        }

        clearDetection();
    }

    public static synchronized void cleanup()
            throws Exception {

        close();

        if (us != null) {

            try {

                us.endSystem();

            } finally {

                us = null;
            }
        }
    }
}