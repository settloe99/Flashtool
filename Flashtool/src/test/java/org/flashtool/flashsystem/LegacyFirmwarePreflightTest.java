package org.flashtool.flashsystem;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class LegacyFirmwarePreflightTest {

    private static final List<String> SELECTED = List.of(
        "cache.sin",
        "kernel.sin",
        "system.sin",
        "userdata.sin"
    );

    private static final Set<String> VERIFIED = Set.of(
        "cache.sin",
        "kernel.sin",
        "system.sin",
        "userdata.sin",
        "loader.sin",
        "amss.sin",
        "boot.sin",
        "simlock.ta"
    );

    @Test
    public void acceptsVerifiedRecoverySelection()
            throws Exception {

        assertEquals(
            LegacyFirmwarePreflight.validateSelection(
                SELECTED, VERIFIED
            ),
            SELECTED
        );
    }

    @Test
    public void rejectsMissingUserdata() {

        expectThrows(
            IOException.class,
            () -> LegacyFirmwarePreflight.validateSelection(
                List.of(
                    "cache.sin",
                    "kernel.sin",
                    "system.sin"
                ),
                VERIFIED
            )
        );
    }

    @Test
    public void rejectsUnsafeComponents() {

        for (String prohibited : List.of(
                "simlock.ta",
                "boot.sin",
                "partition-image.sin",
                "unexpected.sin",
                "../system.sin"
        )) {

            List<String> selection =
                new ArrayList<>(SELECTED);

            selection.add(prohibited);

            expectThrows(
                IOException.class,
                () -> LegacyFirmwarePreflight.validateSelection(
                    selection, VERIFIED
                )
            );
        }
    }

    @Test
    public void rejectsUnverifiedComponent() {

        Set<String> verified =
            new HashSet<>(VERIFIED);

        verified.remove("kernel.sin");

        expectThrows(
            IOException.class,
            () -> LegacyFirmwarePreflight.validateSelection(
                SELECTED, verified
            )
        );
    }

    @Test
    public void rejectsUnverifiedLoader() {

        Set<String> verified =
            new HashSet<>(VERIFIED);

        verified.remove("loader.sin");

        expectThrows(
            IOException.class,
            () -> LegacyFirmwarePreflight.validateSelection(
                SELECTED, verified
            )
        );
    }

    @Test
    public void rejectsDuplicateSelection() {

        List<String> selection =
            new ArrayList<>(SELECTED);

        selection.add("system.sin");

        expectThrows(
            IOException.class,
            () -> LegacyFirmwarePreflight.validateSelection(
                selection, VERIFIED
            )
        );
    }
}