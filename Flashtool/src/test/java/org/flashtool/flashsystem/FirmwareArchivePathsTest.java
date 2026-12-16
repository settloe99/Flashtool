package org.flashtool.flashsystem;

import java.io.IOException;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class FirmwareArchivePathsTest {

    @DataProvider(name = "validPaths")
    public Object[][] validPaths() {

        return new Object[][] {
            {"system.sin", false, "system.sin"},
            {"loader.sin", false, "loader.sin"},
            {"simlock.ta", false, "simlock.ta"},
            {"boot/loader.sin", false, "boot/loader.sin"},
            {"boot/", true, "boot"},
            {"partition/", true, "partition"},
            {"partition/image.sinb", false,
                "partition/image.sin"},
            {"system.sinb", false, "system.sin"},
            {"preset.tab", false, "preset.ta"},
            {"SYSTEM.SINB", false, "SYSTEM.SIN"},
            {"PRESET.TAB", false, "PRESET.TA"},
            {"META-INF/MANIFEST.MF", false,
                "META-INF/MANIFEST.MF"},
            {"custom firmware.fsc", false,
                "custom firmware.fsc"}
        };
    }

    @Test(dataProvider = "validPaths")
    public void acceptsValidPaths(
            String name,
            boolean directory,
            String expected)
            throws Exception {

        assertEquals(
            FirmwareArchivePaths.destinationName(
                name, directory
            ),
            expected
        );
    }

    @DataProvider(name = "unsafePaths")
    public Object[][] unsafePaths() {

        return new Object[][] {
            {null},
            {""},
            {"../outside.sin"},
            {"boot/../../outside.sin"},
            {"/system.sin"},
            {"C:/system.sin"},
            {"C:system.sin"},
            {"C:\\system.sin"},
            {"\\\\server\\share\\system.sin"},
            {"boot\\system.sin"},
            {"boot//system.sin"},
            {"./system.sin"},
            {"boot/./system.sin"},
            {"boot/../system.sin"},
            {"system.sin:stream"},
            {"system.sin."},
            {"system.sin "},
            {" system.sin"},
            {"boot/.. /system.sin"},
            {"CON"},
            {"NUL.sin"},
            {"AUX.ta"},
            {"COM1.sin"},
            {"LPT9.sin"},
            {"CONIN$"},
            {"boot/PRN.sin"},
            {"file?.sin"},
            {"file*.sin"},
            {"bad\u0000name.sin"},
            {"bad\nname.sin"},
            {"bad\tname.sin"},
            {"\u00e9.sin"},
            {"a".repeat(256)},
            {"a/".repeat(33) + "file.sin"},
            {"a".repeat(1025)}
        };
    }

    @Test(
        dataProvider = "unsafePaths",
        expectedExceptions = IOException.class
    )
    public void rejectsUnsafePaths(String name)
            throws Exception {

        FirmwareArchivePaths.destinationName(
            name, false
        );
    }

    @Test
    public void acceptsImplicitAndExplicitDirectory()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("boot/loader.sin", false);
        plan.register("boot/", true);
        plan.register("boot/kernel.sin", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsDuplicateFiles()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("system.sin", false);
        plan.register("system.sin", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsCaseInsensitiveCollision()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("system.sin", false);
        plan.register("SYSTEM.SIN", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsSinConversionCollision()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("system.sin", false);
        plan.register("system.sinb", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTaConversionCollision()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("preset.tab", false);
        plan.register("preset.ta", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsFileUsedAsDirectory()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("boot", false);
        plan.register("boot/loader.sin", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsDirectoryUsedAsFile()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("boot/loader.sin", false);
        plan.register("boot", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsConflictingDirectoryCase()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("boot/loader.sin", false);
        plan.register("BOOT/kernel.sin", false);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsDuplicateExplicitDirectories()
            throws Exception {

        var plan = new FirmwareArchivePaths.Plan();

        plan.register("boot/", true);
        plan.register("boot/", true);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTraversalDirectory()
            throws Exception {

        FirmwareArchivePaths.destinationName(
            "../", true
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInconsistentEntryType()
            throws Exception {

        FirmwareArchivePaths.destinationName(
            "boot/", false
        );
    }
}