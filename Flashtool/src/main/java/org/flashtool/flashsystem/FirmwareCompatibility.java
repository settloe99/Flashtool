package org.flashtool.flashsystem;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

public final class FirmwareCompatibility {

    private FirmwareCompatibility() {
    }

    public enum Status {
        EXACT_MODEL_MATCH,
        LEGACY_METADATA_CONSISTENT,
        INCOMPATIBLE,
        CONFLICTING_METADATA,
        UNRESOLVED
    }

    public record Assessment(
        Status status,
        String message
    ) {
    }

    public static Assessment assess(
            FirmwareIdentity identity,
            String connectedModel,
            String embeddedModel,
            Predicate<String> registeredExactVariant) {

        Objects.requireNonNull(identity);
        Objects.requireNonNull(registeredExactVariant);

        String manifestModel =
            identity.getManifestDevice();

        if (missing(connectedModel)) {
            return result(
                Status.UNRESOLVED,
                "Connected hardware model is unknown."
            );
        }

        if (missing(manifestModel)) {
            return result(
                Status.UNRESOLVED,
                "Firmware manifest identifier is missing."
            );
        }

        if (!registeredExactVariant.test(connectedModel)) {
            return result(
                Status.UNRESOLVED,
                "Connected hardware variant is not recognised."
            );
        }

        List<String> candidates =
            identity.getLegacyCandidates();

        if (!candidates.isEmpty()) {

            if (!candidates.contains(connectedModel)) {
                return result(
                    Status.INCOMPATIBLE,
                    "Connected model is outside the "
                    + "legacy firmware device family."
                );
            }

            if (missing(embeddedModel)) {
                return result(
                    Status.UNRESOLVED,
                    "Legacy firmware requires exact "
                    + "embedded model identification."
                );
            }

            if (!registeredExactVariant.test(embeddedModel)) {
                return result(
                    Status.UNRESOLVED,
                    "Embedded firmware model is not recognised."
                );
            }

            if (!candidates.contains(embeddedModel)) {
                return result(
                    Status.CONFLICTING_METADATA,
                    "Embedded model conflicts with the "
                    + "historical manifest identifier."
                );
            }

            if (!connectedModel.equals(embeddedModel)) {
                return result(
                    Status.INCOMPATIBLE,
                    "Embedded firmware model differs "
                    + "from the connected hardware model."
                );
            }

            return result(
                Status.LEGACY_METADATA_CONSISTENT,
                "Legacy manifest and embedded model "
                + "are consistent with the connected device. "
                + "Further verification is required."
            );
        }

        if (!registeredExactVariant.test(manifestModel)) {
            return result(
                Status.UNRESOLVED,
                "Firmware manifest identifier is not recognised."
            );
        }

        if (!missing(embeddedModel)) {

            if (!manifestModel.equals(embeddedModel)) {
                return result(
                    Status.CONFLICTING_METADATA,
                    "Manifest and embedded firmware "
                    + "model identifiers disagree."
                );
            }
        }

        if (!connectedModel.equals(manifestModel)) {
            return result(
                Status.INCOMPATIBLE,
                "Firmware model differs from "
                + "the connected hardware model."
            );
        }

        return result(
            Status.EXACT_MODEL_MATCH,
            "Firmware manifest matches the "
            + "connected hardware model."
        );
    }

    public static void requireLiveManifestMatch(
            boolean identifiedConnection,
            String connectedModel,
            String manifestModel,
            Predicate<String> registeredVariant)
            throws java.io.IOException {

        if (!identifiedConnection) {
            throw new java.io.IOException(
                "No successfully identified live connection."
            );
        }

        Assessment assessment = assess(
            FirmwareIdentity.fromManifestDevice(manifestModel),
            connectedModel,
            null,
            registeredVariant
        );

        if (assessment.status() != Status.EXACT_MODEL_MATCH) {

            throw new java.io.IOException(
                "Firmware compatibility check failed: "
                + assessment.message()
            );
        }
    }

    public static void requireLegacyRecoveryMatch(
            boolean authorised,
            boolean identifiedConnection,
            String connectedModel,
            String manifestModel,
            String resolvedModel,
            Predicate<String> registeredVariant)
            throws java.io.IOException {

        if (!authorised) {
            throw new java.io.IOException(
                "Legacy firmware recovery is not authorised."
            );
        }

        if (!identifiedConnection) {
            throw new java.io.IOException(
                "No successfully identified live connection."
            );
        }

        Assessment assessment = assess(
            FirmwareIdentity.fromManifestDevice(manifestModel),
            connectedModel,
            resolvedModel,
            registeredVariant
        );

        if (assessment.status()
                != Status.LEGACY_METADATA_CONSISTENT) {

            throw new java.io.IOException(
                "Legacy recovery compatibility check failed: "
                + assessment.message()
            );
        }
    }

    private static boolean missing(String value) {

        return value == null || value.isBlank();
    }

    private static Assessment result(
            Status status,
            String message) {

        return new Assessment(status, message);
    }
}