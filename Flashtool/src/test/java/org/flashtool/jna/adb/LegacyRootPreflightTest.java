package org.flashtool.jna.adb;

import org.testng.annotations.Test;
import static org.testng.Assert.*;

public class LegacyRootPreflightTest {

    @Test
    public void acceptsRestoredNeoVFirmware() {
        assertTrue(
            new AdbUtility.LegacyTestDevice(
                "TEST-XPERIA",
                "MT11i",
                "2.3.4",
                "4.0.2.A.0.42"
            ).hasApprovedFirmware()
        );
    }

    @Test
    public void rejectsNewerFirmware() {
        assertFalse(
            new AdbUtility.LegacyTestDevice(
                "TEST-XPERIA",
                "MT11i",
                "2.3.4",
                "4.0.2.A.0.62"
            ).hasApprovedFirmware()
        );
    }

    @Test
    public void rejectsOtherHardwareVariant() {
        assertFalse(
            new AdbUtility.LegacyTestDevice(
                "TEST-XPERIA",
                "MT11a",
                "2.3.4",
                "4.0.2.A.0.42"
            ).hasApprovedFirmware()
        );
    }

    @Test
    public void rejectsDifferentAndroidVersion() {
        assertFalse(
            new AdbUtility.LegacyTestDevice(
                "TEST-XPERIA",
                "MT11i",
                "4.0.4",
                "4.0.2.A.0.42"
            ).hasApprovedFirmware()
        );
    }
}
