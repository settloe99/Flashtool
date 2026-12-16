package org.flashtool.libusb;

import org.flashtool.jna.libusb.LibUsbLibrary;
import org.flashtool.jna.libusb.libusb_version;

import com.sun.jna.Pointer;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class UsbSystem {
  Pointer context = null;
  byte endpoint_in;
  byte endpoint_out;
  String version;

  public UsbSystem() throws LibUsbException
  {
    initSystem();
  }

  public void initSystem() throws LibUsbException
  {
    Pointer[] p = new Pointer[1];
    try {
	    int result = LibUsbLibrary.libUsb.libusb_init(p);
	    checkError("init", result);
	    this.context = p[0];
	    //LibUsbLibrary.libUsb.libusb_set_debug(this.context, 4);
    }
    catch (UnsatisfiedLinkError e) {
    	throw new LibUsbException("Libusb not found. Minimum libusb version is 1.0.15. It can be downloaded on http://www.libusbx.org");
    }
	try {
		libusb_version v = LibUsbLibrary.libUsb.libusb_get_version();
		if (v.major!=(short)1 || v.minor!=(short)0 || v.micro<(short)15) {
			throw new LibUsbException("Minimum libusb version is 1.0.15. Found "+v.major + "." + v.minor + "." + v.micro);
		}
		version=v.major+"."+v.minor+"."+v.micro;
	}
	catch (UnsatisfiedLinkError e) {
		throw new LibUsbException("A libusb was found but not with the right version. Minimum libusb version is 1.0.15. It can be downloaded on http://www.libusbx.org");
	}
  }

  public String getVersion() {
	  return version;
  }

public UsbDevList getDevices(String vendorid)
        throws LibUsbException {

    UsbDevList list = new UsbDevList();

    Pointer[] devs = new Pointer[1];

    int result =
        LibUsbLibrary.libUsb.libusb_get_device_list(
            context, devs
        );

    checkError("libusb_get_device_list", result);

    if (devs[0] == null) {

        throw new LibUsbException(
            "USB enumeration returned no device list."
        );
    }

    try {

        if (result == 0) {
            return list;
        }

        Pointer[] devices =
            devs[0].getPointerArray(0L, result);

        for (Pointer pointer : devices) {

            if (pointer == null) {
                continue;
            }

            UsbDevice device = new UsbDevice(pointer);

            if (device.getVendor().equalsIgnoreCase(
                    vendorid)) {

                list.addDevice(device);
            }
        }

        return list;

    } catch (LibUsbException | RuntimeException e) {

        list.destroyDevices();

        throw e;

    } finally {

        LibUsbLibrary.libUsb.libusb_free_device_list(
            devs[0], 1
        );
    }
}

  public void endSystem() {
    LibUsbLibrary.libUsb.libusb_exit(this.context);
  }

  public static void checkError(String action, int error) throws LibUsbException {
    switch (error) {
    case -1:
        throw new LibUsbException(action + " : I/O Errors", error);
    case -2:
        throw new LibUsbException(action + " : Invalid parameters", error);
    case -3:
        throw new LibUsbException(action + " : Access error. No permission on device", error);
    case -4:
        throw new LibUsbException(action + " : No device", error);
    case -5:
        throw new LibUsbException(action + " : Device Not found", error);
    case -6:
        throw new LibUsbException(action + " : Device busy", error);
    case -7:
        throw new LibUsbException(action + " : Timeout", error);
    case -8:
        throw new LibUsbException(action + " : Overflow", error);
    case -9:
        throw new LibUsbException(action + " : Pipe error", error);
    case -10:
        throw new LibUsbException(action + " : Interrupted by user", error);
    case -11:
        throw new LibUsbException(action + " : No memory", error);
    case -12:
        throw new LibUsbException(action + " : Not supported", error);
    case -99:
        throw new LibUsbException(action + " : Other", error);
    default:

    if (error < 0) {

        throw new LibUsbException(
            action + " : Unknown libusb error " + error,
            error
        );
    }

    break;
    }
  }
}