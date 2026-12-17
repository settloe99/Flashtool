package org.flashtool.gui.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.flashtool.jna.adb.AdbUtility.LegacyTestDevice;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class LegacyRootSafetyTest {

    private LegacyTestDevice device(String serial) {
        return new LegacyTestDevice(
            serial, "MT11i", "2.3.4", "4.0.2.A.0.42"
        );
    }

    @Test
    public void acceptsUnchangedDevice() throws Exception {
        LegacyRootSafety.requireUnchangedDevice(
            device("TEST-1"), device("TEST-1")
        );
    }

    @Test
    public void rejectsDifferentHandset() {
        expectThrows(
            IOException.class,
            () -> LegacyRootSafety.requireUnchangedDevice(
                device("TEST-1"), device("TEST-2")
            )
        );
    }

    @Test
    public void rejectsMissingAuthorisation() {
        expectThrows(
            IOException.class,
            () -> LegacyRootSafety.requireUnchangedDevice(
                null, device("TEST-1")
            )
        );
    }

    @Test
    public void verifiesAndRejectsModifiedResource()
            throws Exception {

        Path file = Files.createTempFile(
            "legacy-root-test-", ".bin"
        );

        try {

            Files.writeString(file, "abc");

            String expected =
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

            LegacyRootSafety.verifyFingerprint(
                file, 3, expected
            );

            Files.writeString(file, "xyz");

            expectThrows(
                IOException.class,
                () -> LegacyRootSafety.verifyFingerprint(
                    file, 3, expected
                )
            );

        } finally {

            Files.deleteIfExists(file);
        }
    }
}
