package org.flashtool.flashsystem.io;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.flashtool.flashsystem.CommandPacket;
import org.flashtool.flashsystem.S1Command;
import org.flashtool.flashsystem.S1Packet;
import org.flashtool.flashsystem.X10FlashException;
import org.flashtool.libusb.LibUsbException;
import org.flashtool.system.OS;
import org.flashtool.jna.libusb.LibUsbLibrary;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class USBFlash {

	private static int buffersize=512*1024;
	private static int readbuffer=512*1024;
    private static final UsbSessionOwnership ownership =
        new UsbSessionOwnership();

	public static void setUSBBufferSize(int size) {
		buffersize=size;
	}

	public static int getUSBBufferSize() {
		return buffersize;
	}

    public static void open(Object token, String pid)
            throws Exception {

        ownership.open(
            token,
            () -> {

                if (OS.getName().equals("windows")) {

                    USBFlashWin32.windowsOpen(pid);

                } else {

                    USBFlashLinux.linuxOpen(pid);
                }
            },
            USBFlash::closeNative
        );
    }

    public static boolean owns(Object token) {

        return ownership.owns(token);
    }

    public static void close(Object token) {

        ownership.close(token, USBFlash::closeNative);
    }

    private static void closeNative() {

        if (OS.getName().equals("windows")) {

            USBFlashWin32.windowsClose();

        } else {

            USBFlashLinux.linuxClose();
        }
    }

	public static S1Packet writeS1(S1Packet p) throws IOException,X10FlashException {
		write(p.getHeaderWithChecksum());
		if (p.getDataLength()>0) {
			long totalread=0;
			ByteArrayInputStream in = new ByteArrayInputStream(p.getDataArray());
			while (totalread<p.getDataLength()) {
				long remaining = p.getDataLength()-totalread;
				long bufsize=(remaining<buffersize)?remaining:buffersize;
				byte[] buf = new byte[(int)bufsize];
				int read = in.read(buf);
				write(buf);
				totalread+=read;
			}
			in.close();
		}
		write(p.getCRC32());
		return readS1Reply();
	}

	public static void write(byte[] array) throws IOException,X10FlashException {
		if (OS.getName().equals("windows")) {
			USBFlashWin32.windowsWrite(array);
		}
		else {
			USBFlashLinux.linuxWrite(array);
		}
	}

    static final int MAX_EMPTY_READ_ATTEMPTS = 6;

    @FunctionalInterface
    interface ReplyReader {

        byte[] read()
            throws LibUsbException,
                IOException,
                X10FlashException;
    }

    static byte[] readReplyChunk(ReplyReader reader)
            throws IOException, X10FlashException {

        LibUsbException lastTimeout = null;

        for (int attempt = 1;
                attempt <= MAX_EMPTY_READ_ATTEMPTS;
                attempt++) {

            if (Thread.currentThread().isInterrupted()) {

                throw new java.io.InterruptedIOException(
                    "USB response reading interrupted."
                );
            }

            try {

                byte[] data = reader.read();

                if (data != null && data.length > 0) {
                    return data;
                }

            } catch (LibUsbException ex) {

                boolean timeout =
                    ex.getErrorCode().orElse(0) ==
                    LibUsbLibrary.libusb_error
                        .LIBUSB_ERROR_TIMEOUT;

                if (!timeout) {

                    throw new IOException(
                        "USB response reading failed: "
                        + ex.getMessage(),
                        ex
                    );
                }

                lastTimeout = ex;
            }

            log.debug(
                "No USB response data received. "
                + "Attempt " + attempt
                + " of " + MAX_EMPTY_READ_ATTEMPTS
            );
        }

        throw new IOException(
            "No USB response data received after "
            + MAX_EMPTY_READ_ATTEMPTS
            + " attempts.",
            lastTimeout
        );
    }

    public static S1Packet readS1Reply()
            throws X10FlashException, IOException {

        S1Packet p = new S1Packet(new byte[0]);

        while (p.hasMoreToRead()) {

            byte[] data = readReplyChunk(
                () -> read(readbuffer)
            );

            p.addData(data);
        }

        p.validate();

        return p;
    }

    public static CommandPacket readCommandReply(
            boolean withOK)
            throws X10FlashException, IOException {

        log.debug("Reading packet from phone");

        CommandPacket p =
            new CommandPacket(new byte[0], withOK);

        while (p.hasMoreToRead()) {

            byte[] data = readReplyChunk(
                () -> read(readbuffer)
            );

            p.addData(data);
        }

        log.debug("IN : " + p);

        return p;
    }

	private static byte[] read(int length)  throws LibUsbException, IOException,X10FlashException {
		if (OS.getName().equals("windows")) {
			return USBFlashWin32.windowsRead(length);
		}
		else {
			return USBFlashLinux.linuxRead(length);
		}
	}

}