package org.flashtool.gui.tools;

import java.io.IOException;

import org.flashtool.jna.adb.AdbUtility.LegacyTestDevice;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class RootJobSafetyTest {

    @Test
    public void rejectsExecutionWithoutAuthorisation() {

        RootJob job = new RootJob("Unauthorised test");

        expectThrows(
            IOException.class,
            job::doRootzergRush
        );
    }

    @Test
    public void rejectsIncompatibleAuthorisation() {

        RootJob job = new RootJob("Incompatible test");

        LegacyTestDevice device = new LegacyTestDevice(
            "TEST-XPERIA",
            "MT11i",
            "2.3.4",
            "4.0.2.A.0.62"
        );

        expectThrows(
            IOException.class,
            () -> job.authoriseLegacyTest(device)
        );
    }
}
