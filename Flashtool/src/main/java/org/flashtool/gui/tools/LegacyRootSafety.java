package org.flashtool.gui.tools;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import org.flashtool.jna.adb.AdbUtility.LegacyTestDevice;

public final class LegacyRootSafety {

    private LegacyRootSafety() {
    }

    public static void requireUnchangedDevice(
            LegacyTestDevice expected,
            LegacyTestDevice actual) throws IOException {

        if (expected == null
                || actual == null
                || expected.serial() == null
                || expected.serial().isBlank()
                || !expected.hasApprovedFirmware()
                || !actual.hasApprovedFirmware()
                || !expected.equals(actual)) {

            throw new IOException(
                "Authorised development device has changed."
            );
        }
    }

    public static void verifyResources(
            Path customDirectory,
            Path busybox) throws IOException {

        verifyFingerprint(
            customDirectory.resolve(
                "root/ZergRush/zergrush.tar.uue.enc"
            ),
            34045,
            "0ff2291cf39253fea3aedbcec4007dc6a307c7cccc60bccf60828517e3215b49"
        );

        verifyFingerprint(
            customDirectory.resolve(
                "root/subin/Superuser/Superuser.apk"
            ),
            1468798,
            "a9382fe7a139019fdf867ae628fd209abd4320377ddcddcddcbe9ba71c89ec7e"
        );

        verifyFingerprint(
            customDirectory.resolve(
                "root/subin/Superuser/su"
            ),
            380532,
            "66e1730bf72431386e148063a5ffeefc48e09819453e7e7db0ca4eecf0099173"
        );

        verifyFingerprint(
            customDirectory.resolve("shells/rootit"),
            654,
            "535edaea5a365d4bfc3993917653a43ba39418603d775eb522f3c79ef93b4ed9"
        );

        verifyFingerprint(
            customDirectory.resolve("shells/rootit2"),
            2580,
            "4016449b2333dbefb5f689968c8d55e9507e617edf5df7114ab2daeb77b4051a"
        );

        verifyFingerprint(
            busybox,
            1165484,
            "d618410a86c40343fc5f69b68bc26056b9fb24f3c128827a76514a43ae0d918f"
        );
    }

    static void verifyFingerprint(
            Path file,
            long expectedSize,
            String expectedHash) throws IOException {

        if (!Files.isRegularFile(
                file, LinkOption.NOFOLLOW_LINKS)
                || Files.size(file) != expectedSize) {

            throw new IOException(
                "Invalid development resource: " + file.getFileName()
            );
        }

        try {

            MessageDigest digest =
                MessageDigest.getInstance("SHA-256");

            try (InputStream input =
                    new DigestInputStream(
                        Files.newInputStream(file),
                        digest
                    )) {

                input.transferTo(OutputStream.nullOutputStream());
            }

            String actualHash =
                HexFormat.of().formatHex(digest.digest());

            if (!expectedHash.equals(actualHash)) {

                throw new IOException(
                    "Development resource fingerprint mismatch: "
                    + file.getFileName()
                );
            }

        } catch (NoSuchAlgorithmException ex) {

            throw new IOException(
                "SHA-256 unavailable.", ex
            );
        }
    }
}
