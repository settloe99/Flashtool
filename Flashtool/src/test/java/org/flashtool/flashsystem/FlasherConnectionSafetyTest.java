package org.flashtool.flashsystem;

import java.io.IOException;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class FlasherConnectionSafetyTest {

    @Test(expectedExceptions = IOException.class)
    public void s1RejectsFlashWithoutConnection()
            throws Exception {

        Bundle bundle = new Bundle();
        bundle.setSimulate(false);

        Flasher flasher = new S1Flasher(bundle, null);

        flasher.flash();
    }

    @Test(expectedExceptions = IOException.class)
    public void commandRejectsFlashWithoutConnection()
            throws Exception {

        Bundle bundle = new Bundle();
        bundle.setSimulate(false);

        Flasher flasher =
            new CommandFlasher(bundle, null);

        flasher.flash();
    }

    @Test
    public void s1RejectsUnauditedSimulation() {

        Bundle bundle = new Bundle();
        bundle.setSimulate(true);

        Flasher flasher = new S1Flasher(bundle, null);

        assertFalse(flasher.open(true));
        assertFalse(flasher.open(false));
    }

    @Test
    public void commandRejectsUnauditedSimulation() {

        Bundle bundle = new Bundle();
        bundle.setSimulate(true);

        Flasher flasher =
            new CommandFlasher(bundle, null);

        assertFalse(flasher.open(true));
        assertFalse(flasher.open(false));
    }

    @Test(expectedExceptions = IOException.class)
    public void s1RejectsDirectSimulatedFlash()
            throws Exception {

        Bundle bundle = new Bundle();
        bundle.setSimulate(true);

        new S1Flasher(bundle, null).flash();
    }

    @Test(expectedExceptions = IOException.class)
    public void commandRejectsDirectSimulatedFlash()
            throws Exception {

        Bundle bundle = new Bundle();
        bundle.setSimulate(true);

        new CommandFlasher(bundle, null).flash();
    }

    @Test
    public void legacyEnginePropagatesFailure()
            throws Exception {

        Bundle bundle = new Bundle();

        IOException expected =
            new IOException("Injected flash failure");

        S1Flasher flasher = new S1Flasher(bundle, null) {

            @Override
            public void setFlashState(boolean ongoing)
                    throws IOException {

                throw expected;
            }
        };

        IOException actual = expectThrows(
            IOException.class,
            flasher::oldFlashEngine
        );

        assertSame(actual, expected);
    }

    @Test
    public void s1AllowsRepeatedAbortWithoutConnection() {

        Bundle bundle = new Bundle();
        bundle.setSimulate(false);

        Flasher flasher = new S1Flasher(bundle, null);

        flasher.abortConnection();
        flasher.abortConnection();
    }

    @Test
    public void commandAllowsRepeatedAbortWithoutConnection() {

        Bundle bundle = new Bundle();
        bundle.setSimulate(false);

        Flasher flasher = new CommandFlasher(bundle, null);

        flasher.abortConnection();
        flasher.abortConnection();
    }
}