package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.flashtool.flashsystem.io.USBFlash;

public final class S1DeviceIdentification {

    private S1DeviceIdentification() {
    }

    public record DeviceInfo(
        String model,
        String bootVersion
    ) {
    }

    @FunctionalInterface
    interface Exchange {

        byte[] send(int command, byte[] data)
            throws IOException, X10FlashException;
    }

    public static DeviceInfo identify(String expectedModel)
            throws Exception {

        Object token = new Object();

        try {

            USBFlash.open(token, "ADDE");

            S1Packet initial = USBFlash.readS1Reply();

            requireValidReply(initial);

            LoaderInfo loader =
                new LoaderInfo(initial.getDataString());

            String bootVersion = loader.getProperty("VER");

            if (bootVersion == null || bootVersion.isBlank()) {
                throw new IOException(
                    "Unable to identify the device boot version."
                );
            }

            String model = readExpectedModel(
                (command, data) ->
                    sendReadOnly(token, command, data),
                expectedModel
            );

            return new DeviceInfo(model, bootVersion);

        } finally {

            USBFlash.close(token);
        }
    }

    static String readExpectedModel(
            Exchange exchange,
            String expectedModel)
            throws IOException, X10FlashException {

        exchange.send(
            S1Command.CMD09,
            S1Command.VAL2
        );

        byte[] response;

        try {

            response = exchange.send(
                S1Command.CMD12,
                S1Command.TA_MODEL
            );

        } finally {

            exchange.send(
                S1Command.CMD10,
                S1Command.VALNULL
            );
        }

        if (response == null || response.length == 0) {
            throw new IOException(
                "Connected device model is unknown."
            );
        }

        String actualModel = new String(
            response, StandardCharsets.US_ASCII
        );

        if (!expectedModel.equals(actualModel)) {
            throw new IOException(
                "Hardware variant mismatch. Expected "
                + expectedModel
                + ", detected "
                + actualModel
            );
        }

        return actualModel;
    }

    private static byte[] sendReadOnly(
            Object token,
            int command,
            byte[] data)
            throws IOException, X10FlashException {

        boolean allowed =
            (command == S1Command.CMD09
                && Arrays.equals(data, S1Command.VAL2))
            || (command == S1Command.CMD12
                && Arrays.equals(data, S1Command.TA_MODEL))
            || (command == S1Command.CMD10
                && Arrays.equals(data, S1Command.VALNULL));

        if (!allowed) {
            throw new IOException(
                "Prohibited device identification command."
            );
        }

        if (!USBFlash.owns(token)) {
            throw new IOException(
                "USB identification session is unavailable."
            );
        }

        S1Packet reply = USBFlash.writeS1(
            new S1Packet(command, data, false)
        );

        requireValidReply(reply);

        return reply.getDataArray();
    }

    private static void requireValidReply(S1Packet reply)
            throws IOException {

        if (reply == null
                || reply.hasErrors()
                || reply.isMultiPacket()) {

            throw new IOException(
                "Unexpected S1 identification response."
            );
        }
    }
}