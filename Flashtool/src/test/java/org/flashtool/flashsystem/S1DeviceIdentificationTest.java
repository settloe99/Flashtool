package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class S1DeviceIdentificationTest {

    @Test
    public void identifiesExactModel() throws Exception {

        List<Integer> commands = new ArrayList<>();

        String model =
            S1DeviceIdentification.readExpectedModel(
                (command, data) -> {

                    commands.add(command);

                    if (command == S1Command.CMD12) {
                        assertEquals(
                            data,
                            S1Command.TA_MODEL
                        );

                        return "MT11i".getBytes(
                            StandardCharsets.US_ASCII
                        );
                    }

                    return new byte[0];
                },
                "MT11i"
            );

        assertEquals(model, "MT11i");

        assertEquals(
            commands,
            List.of(
                S1Command.CMD09,
                S1Command.CMD12,
                S1Command.CMD10
            )
        );
    }

    @Test
    public void rejectsDifferentVariant() {

        expectThrows(
            IOException.class,
            () -> S1DeviceIdentification.readExpectedModel(
                (command, data) ->
                    "MT11a".getBytes(StandardCharsets.US_ASCII),
                "MT11i"
            )
        );
    }

    @Test
    public void rejectsUnknownModel() {

        expectThrows(
            IOException.class,
            () -> S1DeviceIdentification.readExpectedModel(
                (command, data) -> new byte[0],
                "MT11i"
            )
        );
    }

    @Test
    public void closesPartitionAfterReadFailure() {

        List<Integer> commands = new ArrayList<>();

        expectThrows(
            IOException.class,
            () -> S1DeviceIdentification.readExpectedModel(
                (command, data) -> {

                    commands.add(command);

                    if (command == S1Command.CMD12) {
                        throw new IOException(
                            "Injected read failure"
                        );
                    }

                    return new byte[0];
                },
                "MT11i"
            )
        );

        assertEquals(
            commands,
            List.of(
                S1Command.CMD09,
                S1Command.CMD12,
                S1Command.CMD10
            )
        );
    }
}