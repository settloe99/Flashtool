package org.flashtool.flashsystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;

public final class PartitionZipExtractor {

    private static final String DELIVERY_XML =
        "partition_delivery.xml";

    private PartitionZipExtractor() {
    }

    public static void extract(
            Path source,
            Path destination)
            throws IOException {

        Path requested = destination
            .toAbsolutePath()
            .normalize();

        if (requested.getParent() == null) {

            throw new IOException(
                "Invalid partition extraction destination."
            );
        }

        Path parent = requested.getParent()
            .toRealPath();

        Path target = parent.resolve(
            requested.getFileName()
        );

        if (!Files.notExists(
                target,
                LinkOption.NOFOLLOW_LINKS)) {

            throw new IOException(
                "Partition destination already exists: "
                    + target
            );
        }

        try (
            JarFile archive =
                new JarFile(source.toFile());

            var workspace =
                FirmwarePreparationWorkspace
                    .createForDownload(archive, parent)
        ) {

            List<String> filenames =
                validateEntries(archive);

            for (String filename : filenames) {

                workspace.extract(filename);
            }

            writeDeliveryXml(
                workspace.directory()
                    .resolve(DELIVERY_XML),
                filenames
            );

            // Publish only after every file and the
            // generated XML have been written successfully.
            // Do not replace an existing destination.
            Files.move(
                workspace.directory(),
                target
            );
        }
    }

    static List<String> validateEntries(
            JarFile archive) throws IOException {

        List<String> filenames = new ArrayList<>();

        var entries = archive.entries();

        while (entries.hasMoreElements()) {

            var entry = entries.nextElement();
            String name = entry.getName();

            if (entry.isDirectory()
                    || name.contains("/")) {

                throw new IOException(
                    "Unexpected nested partition entry: "
                    + name
                );
            }

            if (DELIVERY_XML.equalsIgnoreCase(name)) {

                throw new IOException(
                    "Archive conflicts with generated "
                    + "partition delivery XML."
                );
            }

            filenames.add(name);
        }

        if (filenames.isEmpty()) {

            throw new IOException(
                "Partition archive contains no files."
            );
        }

        return filenames;
    }

    static byte[] deliveryXml(List<String> filenames)
            throws IOException {

        Element root =
            new Element("PARTITION_DELIVERY");

        root.setAttribute("FORMAT", "1");

        Element images =
            new Element("PARTITION_IMAGES");

        root.addContent(images);

        for (String filename : filenames) {

            Element file = new Element("FILE");

            file.setAttribute("PATH", filename);

            images.addContent(file);
        }

        Document document = new Document(root);

        XMLOutputter writer = new XMLOutputter(
            Format.getPrettyFormat()
        );

        var output =
            new java.io.ByteArrayOutputStream();

        writer.output(document, output);

        return output.toByteArray();
    }

    private static void writeDeliveryXml(
            Path destination,
            List<String> filenames)
            throws IOException {

        Files.write(
            destination,
            deliveryXml(filenames),
            StandardOpenOption.CREATE_NEW,
            StandardOpenOption.WRITE,
            LinkOption.NOFOLLOW_LINKS
        );
    }
}
