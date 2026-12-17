package org.flashtool.flashsystem;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.jar.JarFile;

public final class LegacyFirmwareRecoveryWorkspace
        implements AutoCloseable {

    private final Path workspace;
    private final Path snapshot;
    private final Bundle bundle;

    private boolean authorised = false;

    private final LegacyFirmwarePreflight.Plan plan;

    private final FirmwareInspectionService.InspectionResult
        inspection;

    private LegacyFirmwareRecoveryWorkspace(
            Path workspace,
            Path snapshot,
            Bundle bundle,
            LegacyFirmwarePreflight.Plan plan,
            FirmwareInspectionService.InspectionResult inspection) {

        this.workspace = workspace;
        this.snapshot = snapshot;
        this.bundle = bundle;
        this.plan = plan;
        this.inspection = inspection;
    }

    public static LegacyFirmwareRecoveryWorkspace prepare(
            Bundle preview,
            FirmwareInspectionService.InspectionResult inspection,
            LegacyFirmwarePreflight.Plan approvedPlan,
            Predicate<String> registered,
            Path referenceLoader,
            String expectedLoaderMd5) throws Exception {

        Path workspace =
            Files.createTempDirectory("flashtool-recovery-");

        Path snapshot =
            workspace.resolve("recovery.ftf");

        Bundle staged = null;

        try {

            inspection.copyVerifiedArchive(
                Path.of(preview.getJarName()),
                snapshot
            );

            staged = new Bundle(
                snapshot.toString(),
                Bundle.JARTYPE
            );

            applySelection(
                staged,
                approvedPlan.selectedComponents()
            );

            LegacyFirmwarePreflight.Plan revalidated =
                LegacyFirmwarePreflight.validate(
                    staged,
                    inspection,
                    registered,
                    referenceLoader,
                    expectedLoaderMd5
                );

            require(
                approvedPlan.equals(revalidated),
                "Staged firmware differs from validated recovery plan."
            );

            require(
                staged.open(),
                "Unable to prepare staged firmware."
            );

            LegacyFirmwareRecoveryWorkspace recovery =
                new LegacyFirmwareRecoveryWorkspace(
                    workspace,
                    snapshot,
                    staged,
                    approvedPlan,
                    inspection
                );

            recovery.verify();

            return recovery;

        } catch (Exception ex) {

            if (staged != null) {
                try {
                    staged.close();
                } catch (Exception cleanup) {
                    ex.addSuppressed(cleanup);
                }
            }

            try {

                Files.deleteIfExists(snapshot);
                Files.deleteIfExists(workspace);

            } catch (IOException cleanup) {

                ex.addSuppressed(cleanup);
            }

            throw ex;
        }
    }

    static void applySelection(
            Bundle bundle,
            List<String> selection) throws IOException {

        Set<String> expected = Set.copyOf(selection);
        Set<String> applied = new HashSet<>();

        for (Category category :
                bundle.getMeta().getAllEntries(false)) {

            require(
                category.getEntries().size() == 1,
                "Unexpected multi-entry legacy category."
            );

            BundleEntry entry =
                category.getEntries().get(0);

            boolean enabled =
                expected.contains(entry.getName());

            if (enabled) {

                require(
                    category.isSin() && !category.isTa(),
                    "Prohibited recovery component."
                );

                applied.add(entry.getName());
            }

            category.setEnabled(enabled);
        }

        require(
            expected.equals(applied),
            "Unable to reproduce validated firmware selection."
        );
    }

    public void authoriseForFlash(int bufferIndex)
            throws IOException {

        require(
            !authorised,
            "Recovery workspace is already authorised."
        );

        require(
            bufferIndex >= 0 && bufferIndex <= 7,
            "Invalid USB buffer selection."
        );

        verify();

        bundle.setSimulate(false);
        bundle.setMaxBuffer(bufferIndex);

        authorised = true;
    }

    public S1Flasher createFlasher(
            org.eclipse.swt.widgets.Shell shell)
            throws IOException {

        require(
            authorised,
            "Recovery workspace is not authorised."
        );

        verify();

        return new S1Flasher(this, shell);
    }

    Bundle bundleForS1() {
        return bundle;
    }

    void requireLiveMatch(
            boolean identified,
            String connectedModel,
            Predicate<String> registered)
            throws IOException {

        FirmwareCompatibility.requireLegacyRecoveryMatch(
            authorised,
            identified,
            connectedModel,
            inspection.manifestDevice(),
            plan.variant(),
            registered
        );
    }

    public void verify() throws IOException {

        require(
            java.util.Objects.equals(
                bundle.getDevice(),
                inspection.manifestDevice()
            )
            && java.util.Objects.equals(
                bundle.getVersion(),
                plan.version()
            ),
            "Prepared firmware identity has changed."
        );

        require(
            !bundle.simulate(),
            "Simulated legacy recovery is not supported."
        );

        require(
            inspection.matchesArchive(snapshot),
            "Staged firmware archive has changed."
        );

        require(
            !bundle.hasCmd25()
                && !bundle.hasFsc()
                && !bundle.hasBootDelivery()
                && !bundle.hasPartitionDelivery(),
            "Prohibited recovery configuration."
        );

        Set<String> expected =
            new HashSet<>(plan.selectedComponents());

        expected.add("loader.sin");

        Set<String> prepared = new HashSet<>();

        Path preparedDirectory = Path.of(
            bundle.getLoader().getAbsolutePath()
        ).getParent();

        try (JarFile jar = new JarFile(snapshot.toFile())) {

            for (Category category :
                    bundle.getMeta().getAllEntries(true)) {

                require(
                    category.isSin()
                        && !category.isTa()
                        && (category.isSoftware()
                            || category.isSystem()),
                    "Prohibited prepared component."
                );

                for (BundleEntry entry :
                        category.getEntries()) {

                    verifyEntry(
                        jar,
                        entry,
                        preparedDirectory
                    );

                    require(
                        prepared.add(entry.getName()),
                        "Duplicate prepared component."
                    );
                }
            }

            BundleEntry loader = bundle.getLoader();

            String loaderHash = verifyEntry(
                jar,
                loader,
                preparedDirectory
            );

            require(
                plan.loaderSha256().equals(loaderHash),
                "Prepared loader fingerprint mismatch."
            );

            prepared.add("loader.sin");
        }

        require(
            expected.equals(prepared),
            "Prepared components differ from recovery plan."
        );

        try (var files = Files.list(preparedDirectory)) {

            Set<String> actual = new HashSet<>();

            for (Path file : files.toList()) {

                require(
                    Files.isRegularFile(
                        file,
                        LinkOption.NOFOLLOW_LINKS
                    ),
                    "Unexpected preparation workspace entry."
                );

                actual.add(
                    file.getFileName().toString()
                );
            }

            require(
                expected.equals(actual),
                "Unexpected files in preparation workspace."
            );
        }
    }

    private static String verifyEntry(
            JarFile jar,
            BundleEntry entry,
            Path preparedDirectory) throws IOException {

        String name = entry.getName();

        Path file = Path.of(entry.getAbsolutePath());

        require(
            preparedDirectory.equals(file.getParent()),
            "Prepared file is outside its workspace."
        );

        require(
            name.equals(file.getFileName().toString()),
            "Prepared filename mismatch."
        );

        require(
            Files.isRegularFile(
                file, LinkOption.NOFOLLOW_LINKS
            ),
            "Prepared file missing: " + name
        );

        var original = jar.getJarEntry(name);

        require(
            original != null,
            "Original archive entry missing: " + name
        );

        require(
            Files.size(file) == original.getSize(),
            "Prepared file size mismatch: " + name
        );

        String expected;
        String actual;

        try (InputStream input =
                jar.getInputStream(original)) {

            expected = sha256(input);
        }

        try (InputStream input =
                Files.newInputStream(file)) {

            actual = sha256(input);
        }

        require(
            expected.equals(actual),
            "Prepared file fingerprint mismatch: " + name
        );

        return actual;
    }

    private static String sha256(InputStream input)
            throws IOException {

        MessageDigest digest;

        try {

            digest = MessageDigest.getInstance("SHA-256");

        } catch (NoSuchAlgorithmException ex) {

            throw new IOException(
                "SHA-256 unavailable.", ex
            );
        }

        byte[] buffer = new byte[64 * 1024];

        int count;

        while ((count = input.read(buffer)) != -1) {

            digest.update(buffer, 0, count);
        }

        return HexFormat.of().formatHex(digest.digest());
    }

    private static void require(
            boolean condition,
            String message) throws IOException {

        if (!condition) {
            throw new IOException(message);
        }
    }

    @Override
    public void close() throws IOException {

        authorised = false;

        try {

            bundle.close();

        } finally {

            Files.deleteIfExists(snapshot);
            Files.deleteIfExists(workspace);
        }
    }
}