package org.flashtool.flashsystem;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class LegacyFirmwareRecoveryWorkspaceTest {

    private Bundle syntheticBundle() throws Exception {

        Bundle bundle = new Bundle();

        bundle.getMeta().setNoErase(null);

        for (String name : List.of(
                "kernel.sin",
                "system.sin",
                "cache.sin",
                "userdata.sin",
                "apps_log.sin",
                "simlock.ta"
        )) {

            bundle.getMeta().process(
                new BundleEntry(new File(name))
            );
        }

        return bundle;
    }

    @Test
    public void reproducesExactRecoverySelection()
            throws Exception {

        Bundle bundle = syntheticBundle();

        List<String> expected = List.of(
            "kernel.sin",
            "system.sin",
            "cache.sin",
            "userdata.sin"
        );

        LegacyFirmwareRecoveryWorkspace.applySelection(
            bundle,
            expected
        );

        Set<String> selected = new HashSet<>();

        for (Category category :
                bundle.getMeta().getAllEntries(true)) {

            for (BundleEntry entry :
                    category.getEntries()) {

                selected.add(entry.getName());
            }
        }

        assertEquals(selected, Set.copyOf(expected));

        assertFalse(
            bundle.getMeta().get("SIMLOCK").isEnabled()
        );

        assertFalse(
            bundle.getMeta().get("APPS_LOG").isEnabled()
        );
    }

    @Test
    public void rejectsTaSelection() throws Exception {

        Bundle bundle = syntheticBundle();

        expectThrows(
            IOException.class,
            () -> LegacyFirmwareRecoveryWorkspace.applySelection(
                bundle,
                List.of("system.sin", "simlock.ta")
            )
        );
    }

    @Test
    public void rejectsMissingComponent() throws Exception {

        Bundle bundle = syntheticBundle();

        expectThrows(
            IOException.class,
            () -> LegacyFirmwareRecoveryWorkspace.applySelection(
                bundle,
                List.of("system.sin", "missing.sin")
            )
        );
    }
}