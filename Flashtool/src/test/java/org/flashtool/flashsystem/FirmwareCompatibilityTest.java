package org.flashtool.flashsystem;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import static org.testng.Assert.*;
import static org.flashtool.flashsystem.FirmwareCompatibility.Status.*;

public class FirmwareCompatibilityTest {

    private static final Set<String> REGISTERED =
        Set.of(
            "MT11i",
            "MT11a",
            "LT15i",
            "LT15a"
        );

    private FirmwareIdentity identity(String device)
            throws Exception {

        Path archive = Files.createTempFile(
            "flashtool-compatibility-", ".ftf"
        );

        try {

            Manifest manifest = new Manifest();

            manifest.getMainAttributes().putValue(
                "Manifest-Version", "1.0"
            );

            if (device != null) {
                manifest.getMainAttributes().putValue(
                    "device", device
                );
            }

            try (JarOutputStream output =
                    new JarOutputStream(
                        Files.newOutputStream(archive),
                        manifest
                    )) {
                // Only the manifest is required.
            }

            try (JarFile jar =
                    new JarFile(archive.toFile())) {

                return FirmwareIdentity.read(jar);
            }

        } finally {

            Files.deleteIfExists(archive);
        }
    }

    @DataProvider(name = "compatibilityCases")
    public Object[][] compatibilityCases() {

        return new Object[][] {

            {
                "MT11i", "MT11i", "MT11i",
                EXACT_MODEL_MATCH
            },
            {
                "MT11i", "MT11i", null,
                EXACT_MODEL_MATCH
            },
            {
                "MT11i", "Ne0V", "MT11i",
                LEGACY_METADATA_CONSISTENT
            },
            {
                "MT11a", "Ne0V", "MT11a",
                LEGACY_METADATA_CONSISTENT
            },
            {
                "MT11i", "Ne0V", "MT11a",
                INCOMPATIBLE
            },
            {
                "MT11a", "Ne0V", "MT11i",
                INCOMPATIBLE
            },
            {
                "MT11i", "Ne0V", "LT15i",
                CONFLICTING_METADATA
            },
            {
                "LT15i", "Ne0V", "MT11i",
                INCOMPATIBLE
            },
            {
                "MT11i", "MT11i", "MT11a",
                CONFLICTING_METADATA
            },
            {
                "MT11i", "LT15i", "LT15i",
                INCOMPATIBLE
            },
            {
                "MT11i", "Ne0V", null,
                UNRESOLVED
            },
            {
                "MT11i", "Ne0V", "",
                UNRESOLVED
            },
            {
                "MT11i", null, "MT11i",
                UNRESOLVED
            },
            {
                "MT11i", "", "MT11i",
                UNRESOLVED
            },
            {
                "MT11i", "UNKNOWN", "MT11i",
                UNRESOLVED
            },
            {
                null, "MT11i", "MT11i",
                UNRESOLVED
            },
            {
                "", "MT11i", "MT11i",
                UNRESOLVED
            },
            {
                "MT11", "MT11i", "MT11i",
                UNRESOLVED
            },
            {
                "MT11i", "Ne0V", "UNKNOWN",
                UNRESOLVED
            },
            {
                "UNKNOWN", "UNKNOWN", "UNKNOWN",
                UNRESOLVED
            }
        };
    }

    @Test(dataProvider = "compatibilityCases")
    public void assessesCompatibility(
            String connected,
            String manifest,
            String embedded,
            FirmwareCompatibility.Status expected)
            throws Exception {

        var result = FirmwareCompatibility.assess(
            identity(manifest),
            connected,
            embedded,
            REGISTERED::contains
        );

        assertEquals(result.status(), expected);

        assertNotNull(result.message());

        assertFalse(result.message().isBlank());
    }

    @Test
    public void acceptsAuthorisedExactLegacyRecovery()
            throws Exception {

        FirmwareCompatibility.requireLegacyRecoveryMatch(
            true,
            true,
            "MT11i",
            "Ne0V",
            "MT11i",
            REGISTERED::contains
        );
    }

    @Test
    public void rejectsUnauthorisedLegacyRecovery() {

        expectThrows(
            java.io.IOException.class,
            () -> FirmwareCompatibility.requireLegacyRecoveryMatch(
                false,
                true,
                "MT11i",
                "Ne0V",
                "MT11i",
                REGISTERED::contains
            )
        );
    }

    @Test
    public void rejectsWrongLegacyHardwareVariant() {

        expectThrows(
            java.io.IOException.class,
            () -> FirmwareCompatibility.requireLegacyRecoveryMatch(
                true,
                true,
                "MT11a",
                "Ne0V",
                "MT11i",
                REGISTERED::contains
            )
        );
    }

    @Test
    public void rejectsLegacyRecoveryWithoutLiveConnection() {

        expectThrows(
            java.io.IOException.class,
            () -> FirmwareCompatibility.requireLegacyRecoveryMatch(
                true,
                false,
                "MT11i",
                "Ne0V",
                "MT11i",
                REGISTERED::contains
            )
        );
    }

    @Test
    public void acceptsIdentifiedMatchingConnection()
            throws Exception {

        FirmwareCompatibility.requireLiveManifestMatch(
            true,
            "MT11i",
            "MT11i",
            REGISTERED::contains
        );
    }

    @DataProvider(name = "rejectedLiveConnections")
    public Object[][] rejectedLiveConnections() {

        return new Object[][] {
            {false, "MT11i", "MT11i"},
            {true, null, "MT11i"},
            {true, "", "MT11i"},
            {true, "MT11i", null},
            {true, "MT11i", ""},
            {true, "MT11i", "MT11a"},
            {true, "MT11i", "LT15i"},
            {true, "MT11i", "Ne0V"},
            {true, "MT11", "MT11"},
            {true, "UNKNOWN", "UNKNOWN"},
            {true, "MT11i", "mt11i"}
        };
    }

    @Test(
        dataProvider = "rejectedLiveConnections",
        expectedExceptions = java.io.IOException.class
    )
    public void rejectsUnsafeLiveConnection(
            boolean identified,
            String connected,
            String manifest)
            throws Exception {

        FirmwareCompatibility.requireLiveManifestMatch(
            identified,
            connected,
            manifest,
            REGISTERED::contains
        );
    }
}