package org.flashtool.flashsystem;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class FirmwareIdentityTest {

    private static final Set<String> REGISTERED =
        Set.of("MT11i", "MT11a", "LT15i");

    private FirmwareIdentity readSyntheticFtf(String device)
            throws Exception {

        Path archive = Files.createTempFile(
            "flashtool-firmware-test-", ".ftf"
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
                // Synthetic metadata-only firmware archive.
            }

            try (JarFile jar = new JarFile(archive.toFile())) {
                return FirmwareIdentity.read(jar);
            }

        } finally {
            Files.deleteIfExists(archive);
        }
    }

    @Test
    public void recognisesRegisteredMt11i() throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf("MT11i");

        assertEquals(
            identity.getRegisteredVariant(REGISTERED::contains),
            "MT11i"
        );
    }

    @Test
    public void preservesMt11aVariant() throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf("MT11a");

        assertEquals(
            identity.getRegisteredVariant(REGISTERED::contains),
            "MT11a"
        );
    }

    @Test
    public void recognisesHistoricalNeoVIdentifier()
            throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf("Ne0V");

        assertEquals(identity.getManifestDevice(), "Ne0V");

        assertEquals(
            identity.getLegacyCandidates(),
            List.of("MT11i", "MT11a")
        );

        assertNull(
            identity.getRegisteredVariant(REGISTERED::contains)
        );
    }

    @Test
    public void resolvesInspectedLegacyVariants()
            throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf("Ne0V");

        assertEquals(
            identity.resolveInspectedLegacyVariant(
                "MT11i", REGISTERED::contains
            ),
            "MT11i"
        );

        assertEquals(
            identity.resolveInspectedLegacyVariant(
                "MT11a", REGISTERED::contains
            ),
            "MT11a"
        );

        assertEquals(identity.getManifestDevice(), "Ne0V");

        assertNull(
            identity.getRegisteredVariant(REGISTERED::contains)
        );
    }

    @Test
    public void rejectsUnsafeLegacyResolution()
            throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf("Ne0V");

        for (String embeddedModel : new String[] {
                null, "", " ", "UNKNOWN", "LT15i", "Ne0V", "mt11i"
        }) {
            assertNull(
                identity.resolveInspectedLegacyVariant(
                    embeddedModel, REGISTERED::contains
                )
            );
        }

        assertNull(
            identity.resolveInspectedLegacyVariant(
                "MT11i", variant -> false
            )
        );
    }

    @Test
    public void rejectsResolutionOfNonLegacyManifest()
            throws Exception {

        for (String manifestModel : new String[] {
                null, "UNKNOWN", "MT11i", "LT15i"
        }) {
            FirmwareIdentity identity =
                readSyntheticFtf(manifestModel);

            assertNull(
                identity.resolveInspectedLegacyVariant(
                    "MT11i", REGISTERED::contains
                )
            );
        }
    }

    @Test
    public void rejectsUnknownFirmwareIdentifier()
            throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf("UNKNOWN");

        assertTrue(identity.getLegacyCandidates().isEmpty());

        assertNull(
            identity.getRegisteredVariant(REGISTERED::contains)
        );
    }

    @Test
    public void handlesMissingDeviceIdentifier()
            throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf(null);

        assertNull(identity.getManifestDevice());

        assertNull(
            identity.getRegisteredVariant(REGISTERED::contains)
        );
    }

    @Test
    public void preservesExistingArcCompatibility()
            throws Exception {

        FirmwareIdentity identity =
            readSyntheticFtf("LT15i");

        assertEquals(
            identity.getRegisteredVariant(REGISTERED::contains),
            "LT15i"
        );
    }
}