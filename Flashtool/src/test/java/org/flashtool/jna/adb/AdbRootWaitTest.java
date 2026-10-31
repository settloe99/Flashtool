
package org.flashtool.jna.adb;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class AdbRootWaitTest {

    private Field adbPathField;
    private String originalAdbPath;
    private Path testDirectory;
    private Path fakeAdb;

    @BeforeMethod
    public void setUp() throws Exception {
        adbPathField =
            AdbUtility.class.getDeclaredField("adbpath");

        adbPathField.setAccessible(true);
        originalAdbPath = (String) adbPathField.get(null);

        testDirectory =
            Files.createTempDirectory("flashtool-adb-test-");

        fakeAdb = testDirectory.resolve("adb");
    }

    @AfterMethod(alwaysRun = true)
    public void tearDown() throws Exception {
        if (adbPathField != null) {
            adbPathField.set(null, originalAdbPath);
        }

        if (testDirectory != null) {
            try (java.util.stream.Stream<Path> paths =
                    Files.walk(testDirectory)) {

                paths.sorted(
                    java.util.Comparator.reverseOrder()
                ).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }
        }
    }

    private void installFakeAdb(String behaviour)
            throws Exception {

        String script =
            "#!/bin/sh\n" +
            "[ \"$1\" = \"-s\" ] || exit 20\n" +
            "[ \"$2\" = \"TEST-XPERIA\" ] || exit 21\n" +
            "[ \"$3\" = \"shell\" ] || exit 22\n" +
            "[ \"$4\" = \"id\" ] || exit 23\n" +
            behaviour;

        Files.writeString(
            fakeAdb, script, StandardCharsets.UTF_8
        );

        assertTrue(fakeAdb.toFile().setExecutable(true));

        adbPathField.set(null, fakeAdb.toString());
    }

    private void installFakeAdbScript(String script)
            throws Exception {

        Files.writeString(
            fakeAdb, script, StandardCharsets.UTF_8
        );

        assertTrue(fakeAdb.toFile().setExecutable(true));
        adbPathField.set(null, fakeAdb.toString());
    }

    @Test
    public void detectsTemporaryRootAccess()
            throws Exception {

        installFakeAdb(
            "echo 'uid=0(root) gid=0(root)'\n"
        );

        assertTrue(
            AdbUtility.waitForRootAdbAfterExploit(
                "TEST-XPERIA", 2
            )
        );
    }

    @Test
    public void rejectsNonRootAccess()
            throws Exception {

        installFakeAdb(
            "echo 'uid=2000(shell) gid=0(root)'\n"
        );

        assertFalse(
            AdbUtility.waitForRootAdbAfterExploit(
                "TEST-XPERIA", 1
            )
        );
    }

    @Test
    public void recoversAfterAdbInterruption()
            throws Exception {

        Path marker = testDirectory.resolve("interrupted");

        installFakeAdb(
            "if [ ! -f '" + marker + "' ]; then\n" +
            "  touch '" + marker + "'\n" +
            "  exit 1\n" +
            "fi\n" +
            "echo 'uid=0(root) gid=0(root)'\n"
        );

        assertTrue(
            AdbUtility.waitForRootAdbAfterExploit(
                "TEST-XPERIA", 5
            )
        );

        assertTrue(Files.exists(marker));
    }

    @Test
    public void waitsForSimulatedReboot() throws Exception {

        Path rebootRequested =
            testDirectory.resolve("reboot-requested");

        Path disconnectionSeen =
            testDirectory.resolve("disconnection-seen");

        String script =
            "#!/bin/sh\n" +
            "[ \"$1\" = \"-s\" ] || exit 20\n" +
            "[ \"$2\" = \"TEST-XPERIA\" ] || exit 21\n" +
            "case \"$3\" in\n" +
            "  reboot)\n" +
            "    touch '" + rebootRequested + "'\n" +
            "    exit 0\n" +
            "    ;;\n" +
            "  get-state)\n" +
            "    if [ -f '" + rebootRequested + "' ] && " +
            "[ ! -f '" + disconnectionSeen + "' ]; then\n" +
            "      touch '" + disconnectionSeen + "'\n" +
            "      exit 1\n" +
            "    fi\n" +
            "    echo device\n" +
            "    ;;\n" +
            "  shell)\n" +
            "    [ \"$4\" = \"getprop sys.boot_completed\" ] || exit 22\n" +
            "    if [ -f '" + disconnectionSeen + "' ]; then\n" +
            "      echo 1\n" +
            "    else\n" +
            "      echo 0\n" +
            "    fi\n" +
            "    ;;\n" +
            "  *) exit 23 ;;\n" +
            "esac\n";

        Files.writeString(
            fakeAdb, script, StandardCharsets.UTF_8
        );

        assertTrue(fakeAdb.toFile().setExecutable(true));

        adbPathField.set(null, fakeAdb.toString());

        AdbUtility.rebootAndWaitForAdb("TEST-XPERIA", 8);

        assertTrue(
            Files.exists(rebootRequested),
            "ADB reboot command was not issued."
        );

        assertTrue(
            Files.exists(disconnectionSeen),
            "Device disconnection was not detected."
        );
    }

    @Test
    public void rejectsFailedRebootCommand() throws Exception {

        String script =
            "#!/bin/sh\n" +
            "[ \"$1\" = \"-s\" ] || exit 20\n" +
            "[ \"$2\" = \"TEST-XPERIA\" ] || exit 21\n" +
            "case \"$3\" in\n" +
            "  get-state) echo device ;;\n" +
            "  reboot) exit 17 ;;\n" +
            "  *) exit 23 ;;\n" +
            "esac\n";

        installFakeAdbScript(script);

        try {
            AdbUtility.rebootAndWaitForAdb(
                "TEST-XPERIA", 4
            );

            fail("Failed reboot command was accepted.");

        } catch (java.io.IOException expected) {
            assertTrue(
                expected.getMessage().contains(
                    "failed to initiate"
                ),
                expected.getMessage()
            );
        }
    }

    @Test
    public void timesOutWhenDeviceNeverReconnects()
            throws Exception {

        Path rebootMarker =
            testDirectory.resolve("reboot-started");

        String script =
            "#!/bin/sh\n" +
            "[ \"$1\" = \"-s\" ] || exit 20\n" +
            "[ \"$2\" = \"TEST-XPERIA\" ] || exit 21\n" +
            "case \"$3\" in\n" +
            "  get-state)\n" +
            "    if [ -f '" + rebootMarker + "' ]; then\n" +
            "      exit 1\n" +
            "    fi\n" +
            "    echo device\n" +
            "    ;;\n" +
            "  reboot)\n" +
            "    touch '" + rebootMarker + "'\n" +
            "    exit 0\n" +
            "    ;;\n" +
            "  *) exit 23 ;;\n" +
            "esac\n";

        installFakeAdbScript(script);

        try {
            AdbUtility.rebootAndWaitForAdb(
                "TEST-XPERIA", 3
            );

            fail("Missing device was accepted as rebooted.");

        } catch (java.io.IOException expected) {
            assertTrue(
                expected.getMessage().contains(
                    "Timed out waiting"
                ),
                expected.getMessage()
            );
        }

        assertTrue(Files.exists(rebootMarker));
    }


    @Test
    public void acceptsInstallationMarkerAfterAdbDisconnect()
            throws Exception {

        AdbUtility.checkRootScriptResult(
            "rootit2",
            1,
            "Installing root files\nFT_ROOT_INSTALL_OK\n",
            ""
        );
    }

    @Test(expectedExceptions = AdbException.class)
    public void rejectsInstallationError() throws Exception {

        AdbUtility.checkRootScriptResult(
            "rootit2",
            0,
            "FTError operation failed, exit code 1",
            ""
        );
    }

    @Test(expectedExceptions = AdbException.class)
    public void rejectsUnexpectedInstallationFailure()
            throws Exception {

        AdbUtility.checkRootScriptResult(
            "rootit2",
            1,
            "Installation interrupted",
            "ADB connection lost"
        );
    }

    @Test(expectedExceptions = AdbException.class)
    public void rejectsSuccessMarkerFromOtherScripts()
            throws Exception {

        AdbUtility.checkRootScriptResult(
            "rootit",
            1,
            "FT_ROOT_INSTALL_OK",
            ""
        );
    }
}