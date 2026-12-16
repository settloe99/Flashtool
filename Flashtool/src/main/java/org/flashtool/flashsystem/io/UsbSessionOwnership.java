package org.flashtool.flashsystem.io;

import java.io.IOException;
import java.util.Objects;

final class UsbSessionOwnership {

    private Object owner;

    @FunctionalInterface
    interface OpenAction {
        void run() throws Exception;
    }

    synchronized void open(
            Object token,
            OpenAction action,
            Runnable cleanup) throws Exception {

        Objects.requireNonNull(token);

        if (owner != null) {

            throw new IOException(
                "Another USB session is already active."
            );
        }

        owner = token;

        try {

            action.run();

        } catch (Exception | Error ex) {

            try {

                cleanup.run();

            } catch (Exception | Error cleanupError) {

                ex.addSuppressed(cleanupError);

            } finally {

                owner = null;
            }

            throw ex;
        }
    }

    synchronized boolean owns(Object token) {

        return token != null && owner == token;
    }

    synchronized boolean close(
            Object token,
            Runnable cleanup) {

        if (!owns(token)) {
            return false;
        }

        try {

            cleanup.run();

            return true;

        } finally {

            owner = null;
        }
    }
}