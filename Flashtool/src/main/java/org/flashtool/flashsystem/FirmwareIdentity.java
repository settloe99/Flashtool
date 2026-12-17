package org.flashtool.flashsystem;

import java.io.IOException;
import java.util.List;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.function.Predicate;

public final class FirmwareIdentity {

    private final String manifestDevice;

    private FirmwareIdentity(String manifestDevice) {
        this.manifestDevice = manifestDevice;
    }

    static FirmwareIdentity fromManifestDevice(String device) {
        return new FirmwareIdentity(device);
    }

    public static FirmwareIdentity read(JarFile archive)
            throws IOException {

        Manifest manifest = archive.getManifest();

        String device = manifest == null
            ? null
            : manifest.getMainAttributes().getValue("device");

        return new FirmwareIdentity(device);
    }

    public String getManifestDevice() {
        return manifestDevice;
    }

    public List<String> getLegacyCandidates() {

        // Historical Xperia Neo V firmware identifier.
        // This identifies a possible device family,
        // not a verified hardware variant.
        if ("Ne0V".equals(manifestDevice)) {
            return List.of("MT11i", "MT11a");
        }

        return List.of();
    }

        public String resolveInspectedLegacyVariant(
                String embeddedModel,
                Predicate<String> registered) {

            if (embeddedModel == null
                    || embeddedModel.isBlank()) {
                return null;
            }

            if (!getLegacyCandidates().contains(embeddedModel)) {
                return null;
            }

            if (!registered.test(embeddedModel)) {
                return null;
            }

            return embeddedModel;
        }

        public String getRegisteredVariant(
                Predicate<String> registered) {

        if (manifestDevice == null
                || manifestDevice.isBlank()) {
            return null;
        }

        // Do not automatically select a hardware variant
        // for an ambiguous legacy identifier.
        if (!getLegacyCandidates().isEmpty()) {
            return null;
        }

        return registered.test(manifestDevice)
            ? manifestDevice
            : null;
    }
}