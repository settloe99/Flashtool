package org.flashtool.flashsystem;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Predicate;
import java.util.Comparator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.CRC32;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CheckedInputStream;

import org.flashtool.parsers.sin.SinFile;

public final class FirmwareInspectionService {

    private static final long MAX_ARCHIVE_SIZE =
        2L * 1024 * 1024 * 1024;

    private static final long MAX_SIN_SIZE =
        1024L * 1024 * 1024;

    private static final int MAX_ARCHIVE_ENTRIES = 4096;

    private FirmwareInspectionService() {
    }

    public record SinComponentResult(
        String filename,
        SinCertificateInspector.CertificateInfo certificate,
        SinIntegrityInspector.IntegrityResult integrity
    ) {
    }

    public record InspectionResult(
        String manifestDevice,
        FirmwareBuildProperties buildProperties,
        List<SinComponentResult> sinComponents,
        String archiveSha256
    ) {
        public InspectionResult {
            sinComponents = List.copyOf(sinComponents);
        }

        public String resolveLegacyVariant(
                Predicate<String> registered) {

            return FirmwareIdentity
                .fromManifestDevice(manifestDevice)
                .resolveInspectedLegacyVariant(
                    buildProperties.getModel(),
                    registered
                );
        }

        public boolean matchesArchive(Path archive)
                throws IOException {

            return archiveSha256.equals(
                fingerprintArchive(
                    archive, OutputStream.nullOutputStream()
                )
            );
        }

        public void copyVerifiedArchive(
                Path archive,
                Path destination) throws IOException {

            boolean created = false;

            try (OutputStream output = Files.newOutputStream(
                    destination,
                    java.nio.file.StandardOpenOption.CREATE_NEW,
                    java.nio.file.StandardOpenOption.WRITE)) {

                created = true;

                String fingerprint =
                    fingerprintArchive(archive, output);

                if (!archiveSha256.equals(fingerprint)) {
                    throw new IOException(
                        "Firmware archive changed after inspection."
                    );
                }

            } catch (IOException | RuntimeException ex) {

                if (created) {
                    try {
                        Files.deleteIfExists(destination);
                    } catch (IOException cleanup) {
                        ex.addSuppressed(cleanup);
                    }
                }

                throw ex;
            }
        }

        public long totalBlocksVerified() {
            return sinComponents.stream()
                .mapToLong(c -> c.integrity().blocksVerified())
                .sum();
        }

        public long totalBytesVerified() {
            return sinComponents.stream()
                .mapToLong(c -> c.integrity().bytesVerified())
                .sum();
        }

        public long uniqueCertificates() {
            return sinComponents.stream()
                .map(c -> c.certificate().sha256Fingerprint())
                .distinct()
                .count();
        }
    }

    public static InspectionResult inspect(Path archive)
            throws IOException {

        if (!Files.isRegularFile(archive)) {
            throw new IOException(
                "Firmware archive not found."
            );
        }

        if (Files.size(archive) > MAX_ARCHIVE_SIZE) {
            throw new IOException(
                "Firmware archive exceeds inspection size limit."
            );
        }

        try (Workspace staging = new Workspace()) {

            Path snapshot =
                staging.directory.resolve("inspection.ftf");

            String fingerprint;

            try (OutputStream output =
                    Files.newOutputStream(snapshot)) {

                fingerprint =
                    fingerprintArchive(archive, output);
            }

            return inspectSnapshot(snapshot, fingerprint);
        }
    }

    private static InspectionResult inspectSnapshot(
            Path archive,
            String fingerprint) throws IOException {

        try (JarFile jar = new JarFile(archive.toFile())) {

            if (jar.size() > MAX_ARCHIVE_ENTRIES) {
                throw new IOException(
                    "Too many firmware archive entries."
                );
            }

            FirmwareIdentity identity =
                FirmwareIdentity.read(jar);

            String manifestDevice =
                identity.getManifestDevice();

            if (manifestDevice == null ||
                    manifestDevice.isBlank()) {
                throw new IOException(
                    "Missing firmware manifest device identifier."
                );
            }

            List<JarEntry> entries = jar.stream()
                .filter(entry ->
                    "system.sin".equalsIgnoreCase(
                        entry.getName()
                    )
                )
                .toList();

            if (entries.size() != 1) {
                throw new IOException(
                    "Expected exactly one system.sin entry."
                );
            }

            JarEntry entry = entries.get(0);

            if (entry.isDirectory() ||
                    entry.getSize() <= 0 ||
                    entry.getSize() > MAX_SIN_SIZE) {

                throw new IOException(
                    "Invalid system.sin entry size."
                );
            }

            try (Workspace workspace = new Workspace()) {

                Path sinPath =
                    workspace.directory.resolve("system.sin");

                Path imagePath =
                    workspace.directory.resolve("system.yaffs2");

                copySin(jar, entry, sinPath);

                long expectedSize =
                    LegacySinInspectionGuard.validate(sinPath);

                if (Files.getFileStore(workspace.directory)
                        .getUsableSpace() < expectedSize) {

                    throw new IOException(
                        "Insufficient temporary storage "
                        + "for firmware inspection."
                    );
                }

                try {

                    SinFile sin = new SinFile(sinPath.toFile());

                    if (sin.getVersion() != 1) {
                        throw new IOException(
                            "Unsupported SIN version."
                        );
                    }

                    if (!"yaffs2".equals(sin.getDataType())) {
                        throw new IOException(
                            "Unsupported firmware filesystem."
                        );
                    }

                    if (sin.getDataSizeBytes() != expectedSize) {
                        throw new IOException(
                            "Inconsistent SIN output size."
                        );
                    }

                    sin.dumpImage();

                } catch (Exception e) {

                    throw new IOException(
                        "Unable to extract firmware filesystem: "
                        + e.getMessage(), e
                    );
                }

                if (!Files.isRegularFile(imagePath) ||
                        Files.size(imagePath) != expectedSize) {

                    throw new IOException(
                        "Incomplete firmware filesystem image."
                    );
                }

                FirmwareBuildProperties properties =
                    Yaffs2BuildPropertiesReader.read(imagePath);

                if (properties.getModel() == null) {
                    throw new IOException(
                        "Embedded firmware model was not found."
                    );
                }

                return new InspectionResult(
                    manifestDevice,
                    properties,
                    inspectSinComponents(jar),
                    fingerprint
                );
            }
        }
    }

    private static String fingerprintArchive(
            Path archive,
            OutputStream output) throws IOException {

        if (!Files.isRegularFile(archive)) {
            throw new IOException(
                "Firmware archive not found."
            );
        }

        if (Files.size(archive) > MAX_ARCHIVE_SIZE) {
            throw new IOException(
                "Firmware archive exceeds inspection size limit."
            );
        }

        MessageDigest digest;

        try {

            digest = MessageDigest.getInstance("SHA-256");

        } catch (NoSuchAlgorithmException ex) {

            throw new IOException(
                "SHA-256 is unavailable.", ex
            );
        }

        byte[] buffer = new byte[64 * 1024];

        long total = 0;

        try (InputStream input =
                Files.newInputStream(archive)) {

            int count;

            while ((count = input.read(buffer)) != -1) {

                total += count;

                if (total > MAX_ARCHIVE_SIZE) {
                    throw new IOException(
                        "Firmware archive exceeds inspection size limit."
                    );
                }

                digest.update(buffer, 0, count);

                output.write(buffer, 0, count);
            }
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    private static List<SinComponentResult> inspectSinComponents(
            JarFile jar) throws IOException {

        List<SinComponentResult> results = new ArrayList<>();

        Set<String> names = new HashSet<>();

        long totalSize = 0;

        List<JarEntry> entries = jar.stream()
            .filter(entry -> entry.getName()
                .toLowerCase(Locale.ROOT).endsWith(".sin"))
            .toList();

        if (entries.isEmpty()) {
            throw new IOException(
                "No SIN components found in firmware archive."
            );
        }

        for (JarEntry entry : entries) {

            String name = entry.getName();

            if (!names.add(name.toLowerCase(Locale.ROOT))) {
                throw new IOException(
                    "Duplicate SIN component: " + name
                );
            }

            if (entry.isDirectory()
                    || entry.getSize() <= 0
                    || entry.getSize() > MAX_SIN_SIZE) {

                throw new IOException(
                    "Invalid SIN component size: " + name
                );
            }

            totalSize += entry.getSize();

            if (totalSize > MAX_ARCHIVE_SIZE) {
                throw new IOException(
                    "Combined SIN size exceeds inspection limit."
                );
            }
        }

        for (JarEntry entry : entries) {

            String name = entry.getName();

            try {

                SinCertificateInspector.CertificateInfo certificate;

                try (InputStream input =
                        jar.getInputStream(entry)) {

                    certificate =
                        SinCertificateInspector.inspect(input);
                }

                SinIntegrityInspector.IntegrityResult integrity;

                try (CheckedInputStream input =
                        new CheckedInputStream(
                            jar.getInputStream(entry),
                            new CRC32()
                        )) {

                    integrity = SinIntegrityInspector.inspect(
                        input, entry.getSize()
                    );

                    if (input.getChecksum().getValue()
                            != entry.getCrc()) {

                        throw new IOException(
                            "Archive CRC mismatch."
                        );
                    }
                }

                results.add(
                    new SinComponentResult(
                        name, certificate, integrity
                    )
                );

            } catch (IOException ex) {

                throw new IOException(
                    "Unable to verify SIN component "
                    + name + ": " + ex.getMessage(),
                    ex
                );
            }
        }

        return List.copyOf(results);
    }

    private static void copySin(
            JarFile jar,
            JarEntry entry,
            Path destination) throws IOException {

        long total = 0;

        CRC32 crc = new CRC32();

        byte[] buffer = new byte[64 * 1024];

        try (
            InputStream input = jar.getInputStream(entry);
            OutputStream output =
                Files.newOutputStream(destination)
        ) {

            int count;

            while ((count = input.read(buffer)) != -1) {

                total += count;

                if (total > MAX_SIN_SIZE ||
                        total > entry.getSize()) {

                    throw new IOException(
                        "SIN extraction exceeds size limit."
                    );
                }

                crc.update(buffer, 0, count);

                output.write(buffer, 0, count);
            }
        }

        if (total != entry.getSize()) {
            throw new IOException(
                "Incomplete system.sin archive entry."
            );
        }

        if (crc.getValue() != entry.getCrc()) {
            throw new IOException(
                "system.sin archive checksum mismatch."
            );
        }
    }

    private static final class Workspace
            implements AutoCloseable {

        private final Path directory;

        private Workspace() throws IOException {

            directory = Files.createTempDirectory(
                "flashtool-firmware-inspection-"
            );
        }

        @Override
        public void close() throws IOException {

            List<Path> paths;

            try (var stream = Files.walk(directory)) {

                paths = stream
                    .sorted(Comparator.reverseOrder())
                    .toList();
            }

            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        }
    }
}