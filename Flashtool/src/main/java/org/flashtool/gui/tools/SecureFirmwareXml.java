package org.flashtool.gui.tools;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import javax.xml.XMLConstants;

import org.flashtool.flashsystem.FirmwareArchivePaths;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;
import org.xml.sax.SAXException;

public final class SecureFirmwareXml {

    public static final int MAX_XML_BYTES =
        4 * 1024 * 1024;

    private SecureFirmwareXml() {
    }

    public static Document read(File source)
            throws IOException, JDOMException {

        byte[] xml;

        try (var input =
                Files.newInputStream(source.toPath())) {

            xml = input.readNBytes(
                MAX_XML_BYTES + 1
            );
        }

        if (xml.length > MAX_XML_BYTES) {

            throw new IOException(
                "Firmware XML exceeds size limit."
            );
        }

        SAXBuilder builder = new SAXBuilder();

        builder.setFeature(
            XMLConstants.FEATURE_SECURE_PROCESSING,
            true
        );

        builder.setFeature(
            "http://apache.org/xml/features/disallow-doctype-decl",
            true
        );

        builder.setFeature(
            "http://xml.org/sax/features/external-general-entities",
            false
        );

        builder.setFeature(
            "http://xml.org/sax/features/external-parameter-entities",
            false
        );

        builder.setFeature(
            "http://apache.org/xml/features/nonvalidating/load-external-dtd",
            false
        );

        builder.setFeature(
            "http://apache.org/xml/features/xinclude",
            false
        );

        builder.setProperty(
            XMLConstants.ACCESS_EXTERNAL_DTD,
            ""
        );

        builder.setProperty(
            XMLConstants.ACCESS_EXTERNAL_SCHEMA,
            ""
        );

        builder.setExpandEntities(false);

        builder.setEntityResolver(
            (publicId, systemId) -> {

                throw new SAXException(
                    "External XML resources are prohibited."
                );
            }
        );

        try (var input =
                new ByteArrayInputStream(xml)) {

            return builder.build(input);
        }
    }

    public static String validateDeliveryPath(
            String path) throws IOException {

        if (path == null || path.isBlank()) {

            throw new IOException(
                "Missing firmware delivery path."
            );
        }

        // Reuse the archive path security policy.
        FirmwareArchivePaths.destinationName(
            path, false
        );

        // Preserve the original archive reference.
        return path;
    }

    public static Element requireChild(
            Element parent, String name)
            throws IOException {

        Element child = parent.getChild(name);

        if (child == null) {

            throw new IOException(
                "Missing firmware XML element: " + name
            );
        }

        return child;
    }

    public static String requireAttribute(
            Element element, String name)
            throws IOException {

        String value =
            element.getAttributeValue(name);

        if (value == null || value.isBlank()) {

            throw new IOException(
                "Missing firmware XML attribute: " + name
            );
        }

        return value;
    }
}