package org.flashtool.libusb;

import java.util.Iterator;
import java.util.Vector;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class UsbDevList {

	Vector<UsbDevice> list = new Vector<UsbDevice>();

	public void addDevice(UsbDevice d)
            throws LibUsbException {

        try {

            d.setConfiguration();

        } catch (Exception e) {

            throw new LibUsbException(
                "Unable to configure enumerated USB device.",
                e
            );
        }

        d.ref();
        list.add(d);
    }

	public Iterator<UsbDevice> getDevices() {
		return list.iterator();
	}

	public void destroyDevices() {

        try {

            for (UsbDevice device : list) {

                try {

                    device.destroy();

                } catch (Exception e) {

                    log.warn(
                        "Unable to release enumerated USB device",
                        e
                    );
                }
            }

        } finally {

            list.clear();
        }
    }

	public int size() {
		return list.size();
	}

	public UsbDevice get(int index) {
		return list.get(index);
	}

    public UsbDevice take(int index) {

        return list.remove(index);
    }

}