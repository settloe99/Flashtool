package org.flashtool.flashsystem;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.jar.JarFile;

public final class LegacyFirmwarePreflight {

    private static final Set<String> ALLOWED = Set.of(
        "adsp.sin",
        "amss.sin",
        "amss_fs.sin",
        "apps_log.sin",
        "cache.sin",
        "fota0.sin",
        "fota1.sin",
        "kernel.sin",
        "system.sin",
        "userdata.sin"
    );

    private static final Set<String> REQUIRED = Set.of(
        "cache.sin",
        "kernel.sin",
        "system.sin",
        "userdata.sin"
    );

    private static final Set<String> WITH_SPARE = Set.of(
        "cache.sin",
        "system.sin",
        "userdata.sin"
    );

    private static final int MAX_LOADER_SIZE =
        4 * 1024 * 1024;

    private LegacyFirmwarePreflight() {
    }

    public record Plan(
        String variant,
        String version,
        String archiveSha256,
        String loaderSha256,
        List<String> selectedComponents
    ) {
        public Plan {
            selectedComponents =
                List.copyOf(selectedComponents);
        }
    }

    public static Plan validate(
            Bundle bundle,
            FirmwareInspectionService.InspectionResult inspection,
            Predicate<String> registered,
            Path referenceLoader,
            String expectedLoaderMd5) throws IOException {

        String variant =
            inspection.resolveLegacyVariant(registered);

        require(
            variant != null,
            "Firmware variant remains unresolved."
        );

        require(
            "Ne0V".equals(inspection.manifestDevice()),
            "Unsupported legacy firmware family."
        );

        require(
            Objects.equals(
                bundle.getDevice(),
                inspection.manifestDevice()
            ),
            "Firmware manifest does not match inspection."
        );

        require(
            Objects.equals(
                bundle.getVersion(),
                inspection.buildProperties().getBuildNumber()
            ),
            "Manifest version differs from embedded build."
        );

        require(
            !bundle.hasCmd25(),
            "Final verification must remain enabled."
        );

        require(
            !bundle.hasFsc()
                && !bundle.hasBootDelivery()
                && !bundle.hasPartitionDelivery(),
            "Scripts and boot or partition delivery are prohibited."
        );

        require(
            bundle.hasLoader(),
            "Firmware loader is missing."
        );

        Set<String> verified = new HashSet<>();

        for (var component : inspection.sinComponents()) {

            require(
                component.integrity().blocksVerified() > 0,
                "Unverified SIN component."
            );

            require(
                verified.add(component.filename()),
                "Duplicate inspected component."
            );
        }

        List<String> selected = new ArrayList<>();

        for (Category category :
                bundle.getMeta().getAllEntries(true)) {

            require(
                !category.isTa() && category.isSin(),
                "Non-SIN or TA component selected."
            );

            for (BundleEntry entry : category.getEntries()) {
                selected.add(entry.getName());
            }
        }

        List<String> validated =
            validateSelection(selected, verified);

        require(
            "loader.sin".equals(bundle.getLoader().getName()),
            "Unexpected firmware loader."
        );

        Path workspace =
            Files.createTempDirectory("flashtool-preflight-");

        Path snapshot =
            workspace.resolve("verified.ftf");

        try {

            inspection.copyVerifiedArchive(
                Path.of(bundle.getJarName()),
                snapshot
            );

            String loaderSha256 = validateSnapshot(
                snapshot,
                inspection,
                bundle.getVersion(),
                verified,
                referenceLoader,
                expectedLoaderMd5
            );

            return new Plan(
                variant,
                bundle.getVersion(),
                inspection.archiveSha256(),
                loaderSha256,
                validated
            );

        } finally {

            Files.deleteIfExists(snapshot);
            Files.deleteIfExists(workspace);
        }
    }

    static List<String> validateSelection(
            List<String> selected,
            Set<String> verified) throws IOException {

        Set<String> unique = new HashSet<>();

        for (String component : selected) {

            require(
                ALLOWED.contains(component),
                "Prohibited firmware component: " + component
            );

            require(
                verified.contains(component),
                "Component has not been verified: " + component
            );

            require(
                unique.add(component),
                "Duplicate selected component: " + component
            );
        }

        require(
            verified.contains("loader.sin"),
            "Loader has not been verified."
        );

        require(
            unique.containsAll(REQUIRED),
            "Recovery requires SYSTEM, KERNEL, CACHE and USERDATA."
        );

        return unique.stream().sorted().toList();
    }

    private static String validateSnapshot(
            Path snapshot,
            FirmwareInspectionService.InspectionResult inspection,
            String version,
            Set<String> verified,
            Path referenceLoader,
            String expectedLoaderMd5) throws IOException {

        try (JarFile jar = new JarFile(snapshot.toFile())) {

            FirmwareIdentity identity =
                FirmwareIdentity.read(jar);

            require(
                Objects.equals(
                    identity.getManifestDevice(),
                    inspection.manifestDevice()
                ),
                "Staged manifest identifier mismatch."
            );

            require(
                Objects.equals(
                    jar.getManifest().getMainAttributes()
                        .getValue("version"),
                    version
                ),
                "Staged firmware version mismatch."
            );

            Set<String> seen = new HashSet<>();
            Set<String> seenSin = new HashSet<>();

            var entries = jar.entries();

            while (entries.hasMoreElements()) {

                var entry = entries.nextElement();
                String name = entry.getName();

                require(
                    seen.add(name),
                    "Duplicate archive entry: " + name
                );

                if ("META-INF/".equals(name)
                        || "META-INF/MANIFEST.MF".equals(name)
                        || "simlock.ta".equals(name)) {

                    continue;
                }

                require(
                    ALLOWED.contains(name)
                        || "loader.sin".equals(name),
                    "Unexpected archive entry: " + name
                );

                require(
                    verified.contains(name),
                    "Archive contains an unverified SIN: " + name
                );

                seenSin.add(name);

                try (InputStream input =
                        jar.getInputStream(entry)) {

                    byte[] header = input.readNBytes(15);

                    require(
                        header.length == 15 && header[0] == 1,
                        "Unsupported SIN header: " + name
                    );

                    int expectedType =
                        "loader.sin".equals(name)
                            ? 0x00
                            : WITH_SPARE.contains(name)
                                ? 0x0A
                                : 0x09;

                    require(
                        Byte.toUnsignedInt(header[6])
                            == expectedType,
                        "Unexpected SIN payload type: " + name
                    );
                }
            }

            require(
                seenSin.equals(verified),
                "Staged SIN inventory differs from inspection."
            );

            require(
                Files.isRegularFile(referenceLoader),
                "Registered device loader not found."
            );

            byte[] bundled;
            byte[] reference;

            var loaderEntry = jar.getJarEntry("loader.sin");

            require(
                loaderEntry != null,
                "Staged firmware loader not found."
            );

            try (InputStream input =
                    jar.getInputStream(loaderEntry)) {

                bundled =
                    input.readNBytes(MAX_LOADER_SIZE + 1);
            }

            try (InputStream input =
                    Files.newInputStream(referenceLoader)) {

                reference =
                    input.readNBytes(MAX_LOADER_SIZE + 1);
            }

            require(
                bundled.length > 0
                    && bundled.length <= MAX_LOADER_SIZE
                    && reference.length <= MAX_LOADER_SIZE,
                "Invalid loader size."
            );

            require(
                MessageDigest.isEqual(bundled, reference),
                "Bundled loader differs from registered device loader."
            );

            require(
                digest("MD5", bundled)
                    .equalsIgnoreCase(expectedLoaderMd5),
                "Loader differs from device database checksum."
            );

            return digest("SHA-256", bundled);
        }
    }

    private static String digest(
            String algorithm, byte[] data) throws IOException {

        try {

            return HexFormat.of().formatHex(
                MessageDigest.getInstance(algorithm)
                    .digest(data)
            );

        } catch (NoSuchAlgorithmException ex) {

            throw new IOException(
                "Digest algorithm unavailable.", ex
            );
        }
    }

    private static void require(
            boolean condition, String message)
            throws IOException {

        if (!condition) {
            throw new IOException(message);
        }
    }
}