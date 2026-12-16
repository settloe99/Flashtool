package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class CommandPacketTest {

    private CommandPacket packet(String response) {

        return new CommandPacket(
            response.getBytes(
                StandardCharsets.US_ASCII
            ),
            true
        );
    }

    @Test
    public void acceptsSuccessfulResponse()
            throws Exception {

        assertEquals(
            packet("OKAYMT11i")
                .requireSuccessfulMessage(),
            "MT11i"
        );
    }

    @Test
    public void acceptsEmptySuccessfulResponse()
            throws Exception {

        assertEquals(
            packet("OKAY")
                .requireSuccessfulMessage(),
            ""
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsFailedResponse()
            throws Exception {

        packet("FAILUnknown variable")
            .requireSuccessfulMessage();
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsModelInFailedResponse()
            throws Exception {

        packet("FAILMT11i")
            .requireSuccessfulMessage();
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsIncompleteResponse()
            throws Exception {

        packet("OK")
            .requireSuccessfulMessage();
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnknownResponse()
            throws Exception {

        packet("TESTMT11i")
            .requireSuccessfulMessage();
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnfinishedDataResponse()
            throws Exception {

        packet("DATA")
            .requireSuccessfulMessage();
    }

    @Test
    public void acceptsFragmentedSuccessfulResponse()
            throws Exception {

        CommandPacket reply = packet("OK");

        reply.addData(
            "AYMT11i".getBytes(
                StandardCharsets.US_ASCII
            )
        );

        assertEquals(
            reply.requireSuccessfulMessage(),
            "MT11i"
        );
    }
}