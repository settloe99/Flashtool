package org.flashtool.libusb;

import java.util.OptionalInt;

public class LibUsbException extends Exception {

    private static final long serialVersionUID = 1L;

    private final Integer errorCode;

    public LibUsbException(String msg) {

        super(msg);
        this.errorCode = null;
    }

    public LibUsbException(String msg, Throwable cause) {

        super(msg, cause);
        this.errorCode = null;
    }

    public LibUsbException(String msg, int errorCode) {

        super(msg);
        this.errorCode = errorCode;
    }

    public LibUsbException(
            String msg,
            int errorCode,
            Throwable cause) {

        super(msg, cause);
        this.errorCode = errorCode;
    }

    public OptionalInt getErrorCode() {

        return errorCode == null
            ? OptionalInt.empty()
            : OptionalInt.of(errorCode);
    }
}