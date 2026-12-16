package org.flashtool.flashsystem;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class FirmwareArchivePaths {

    private static final int MAX_PATH_LENGTH = 1024;
    private static final int MAX_SEGMENT_LENGTH = 255;
    private static final int MAX_DEPTH = 32;

    private FirmwareArchivePaths() {
    }

    public static String destinationName(
            String name, boolean directory)
            throws IOException {

        require(
            name != null && !name.isEmpty(),
            "Missing archive entry name."
        );

        require(
            name.length() <= MAX_PATH_LENGTH,
            "Archive path exceeds length limit."
        );

        require(
            name.endsWith("/") == directory,
            "Inconsistent archive entry type."
        );

        String relative = directory
            ? name.substring(0, name.length() - 1)
            : name;

        String[] segments = relative.split("/", -1);

        require(
            segments.length <= MAX_DEPTH,
            "Archive path exceeds depth limit."
        );

        for (String segment : segments) {
            validateSegment(segment);
        }

        if (!directory) {

            String lower =
                relative.toLowerCase(Locale.ROOT);

            // Preserve legacy firmware filename conversion.
            if (lower.endsWith(".sinb")
                    || lower.endsWith(".tab")) {

                relative = relative.substring(
                    0, relative.length() - 1
                );
            }
        }

        return relative;
    }

    private static void validateSegment(String segment)
            throws IOException {

        require(
            !segment.isEmpty(),
            "Empty archive path segment."
        );

        require(
            !segment.equals(".")
                && !segment.equals(".."),
            "Unsafe archive path segment."
        );

        require(
            segment.length() <= MAX_SEGMENT_LENGTH,
            "Archive filename exceeds length limit."
        );

        require(
            !segment.startsWith(" ")
                && !segment.endsWith(" ")
                && !segment.endsWith("."),
            "Unsafe filename boundary."
        );

        for (int i = 0; i < segment.length(); i++) {

            char c = segment.charAt(i);

            require(
                c >= 32 && c <= 126,
                "Unsupported archive filename character."
            );

            require(
                "\\:*?\"<>|".indexOf(c) == -1,
                "Unsafe archive filename character."
            );
        }

        String upper =
            segment.toUpperCase(Locale.ROOT);

        int dot = upper.indexOf('.');

        String stem = dot >= 0
            ? upper.substring(0, dot)
            : upper;

        stem = stem.stripTrailing();

        require(
            !stem.matches(
                "CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]"
                + "|CONIN\\$|CONOUT\\$"
            ),
            "Reserved filesystem device name."
        );
    }

    private record Entry(
        String path,
        boolean directory,
        boolean explicit
    ) {
    }

    public static final class Plan {

        private final Map<String, Entry> entries =
            new HashMap<>();

        public String register(
                String name, boolean directory)
                throws IOException {

            return register(name, directory, true);
        }

        String register(
                String name,
                boolean directory,
                boolean convertFilename)
                throws IOException {

            String destination =
                destinationName(name, directory);

            if (!convertFilename && !directory) {
                destination = name;
            }

            String[] segments = destination.split("/");

            Map<String, Entry> pending =
                new HashMap<>();

            String path = "";

            for (int i = 0; i < segments.length; i++) {

                path = path.isEmpty()
                    ? segments[i]
                    : path + "/" + segments[i];

                boolean last =
                    i == segments.length - 1;

                boolean isDirectory =
                    !last || directory;

                String key =
                    path.toLowerCase(Locale.ROOT);

                Entry previous = entries.get(key);

                if (previous != null) {

                    require(
                        previous.path().equals(path),
                        "Case-insensitive archive collision: "
                            + path
                    );

                    require(
                        previous.directory() == isDirectory,
                        "Archive file/directory conflict: "
                            + path
                    );

                    require(
                        !last || !previous.explicit(),
                        "Duplicate archive destination: "
                            + path
                    );
                }

                pending.put(
                    key,
                    new Entry(
                        path,
                        isDirectory,
                        last || (
                            previous != null
                            && previous.explicit()
                        )
                    )
                );
            }

            // Only retain registrations after every
            // path component has passed validation.
            entries.putAll(pending);

            return destination;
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