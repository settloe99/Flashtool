package org.flashtool.flashsystem;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class FirmwareBuildProperties {

    private static final int MAX_SIZE = 256 * 1024;

    private static final Set<String> RELEVANT_PROPERTIES =
        Set.of(
            "ro.product.model",
            "ro.product.device",
            "ro.product.name",
            "ro.build.version.release",
            "ro.build.display.id",
            "ro.build.fingerprint"
        );

    private final Map<String, String> properties;

    private FirmwareBuildProperties(
            Map<String, String> properties) {

        this.properties = Map.copyOf(properties);
    }

    public static FirmwareBuildProperties read(
            InputStream input) throws IOException {

        byte[] data = input.readNBytes(MAX_SIZE + 1);

        if (data.length > MAX_SIZE) {
            throw new IOException(
                "Android build properties exceed size limit."
            );
        }

        String content = new String(
            data, StandardCharsets.UTF_8
        );

        Map<String, String> properties =
            new LinkedHashMap<>();

        for (String rawLine : content.split("\\R")) {

            String line = rawLine.trim();

            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }

            int separator = line.indexOf('=');

            if (separator < 1) {
                continue;
            }

            String key = line.substring(
                0, separator
            ).trim();

            String value = line.substring(
                separator + 1
            ).trim();

            if (!RELEVANT_PROPERTIES.contains(key)
                    || value.isEmpty()) {
                continue;
            }

            String previous =
                properties.putIfAbsent(key, value);

            if (previous != null &&
                    !previous.equals(value)) {

                throw new IOException(
                    "Conflicting firmware property: " + key
                );
            }
        }

        return new FirmwareBuildProperties(properties);
    }

    public String getModel() {
        return properties.get("ro.product.model");
    }

    public String getDevice() {
        return properties.get("ro.product.device");
    }

    public String getProductName() {
        return properties.get("ro.product.name");
    }

    public String getAndroidVersion() {
        return properties.get("ro.build.version.release");
    }

    public String getBuildNumber() {
        return properties.get("ro.build.display.id");
    }

    public String getFingerprint() {
        return properties.get("ro.build.fingerprint");
    }

    public Map<String, String> getProperties() {
        return properties;
    }
}