package org.flashtool.gui.tools;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.flashtool.system.XMLUpdate;

import org.jdom2.JDOMException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.xml.parsers.DocumentBuilderFactory;

import org.flashtool.system.XMLFwInfo;
import org.flashtool.xmlcombiner.XmlCombiner;
import org.xml.sax.SAXException;

import static org.testng.Assert.*;

public class SecureFirmwareXmlTest {

    @FunctionalInterface
    private interface XmlAction {

        void run(File file) throws Exception;
    }

    private void withXml(
            String content, XmlAction action)
            throws Exception {

        Path file = Files.createTempFile(
            "flashtool-xml-test-", ".xml"
        );

        try {

            Files.writeString(file, content);

            action.run(file.toFile());

        } finally {

            Files.deleteIfExists(file);
        }
    }

    @Test
    public void acceptsOrdinaryXml()
            throws Exception {

        withXml(
            "<ROOT><VALUE>Test</VALUE></ROOT>",
            file -> {

                var document =
                    SecureFirmwareXml.read(file);

                assertEquals(
                    document.getRootElement()
                        .getChildText("VALUE"),
                    "Test"
                );
            }
        );
    }

    @Test
    public void acceptsValidPartitionDelivery()
            throws Exception {

        withXml(
            """
            <ROOT>
                <PARTITION_IMAGES>
                    <FILE PATH="partition-image.sin"/>
                </PARTITION_IMAGES>
            </ROOT>
            """,
            file -> {

                var delivery =
                    new XMLPartitionDelivery(file);

                var files = delivery.getFiles();

                assertEquals(
                    files.nextElement(),
                    "partition-image.sin"
                );

                assertFalse(
                    files.hasMoreElements()
                );
            }
        );
    }

    @Test
    public void acceptsBasicBootDeliveryMetadata()
            throws Exception {

        withXml(
            """
            <ROOT SPACE_ID="TEST"
                  VERSION="TEST_123"/>
            """,
            file -> {

                var delivery =
                    new XMLBootDelivery(file);

                assertEquals(
                    delivery.getBootVersion(),
                    "123"
                );
            }
        );
    }

    @Test
    public void treatsSpaceIdAsLiteralText()
            throws Exception {

        withXml(
            """
            <ROOT SPACE_ID="TEST."
                  VERSION="TEST._123"/>
            """,
            file -> {

                var delivery =
                    new XMLBootDelivery(file);

                assertEquals(
                    delivery.getBootVersion(),
                    "123"
                );
            }
        );
    }

    @Test(expectedExceptions = JDOMException.class)
    public void rejectsDoctypeDeclaration()
            throws Exception {

        withXml(
            """
            <!DOCTYPE ROOT>
            <ROOT/>
            """,
            file -> SecureFirmwareXml.read(file)
        );
    }

    @Test(expectedExceptions = JDOMException.class)
    public void rejectsInternalEntityDeclaration()
            throws Exception {

        withXml(
            """
            <!DOCTYPE ROOT [
                <!ENTITY example "Test">
            ]>
            <ROOT>&example;</ROOT>
            """,
            file -> SecureFirmwareXml.read(file)
        );
    }

    @Test(expectedExceptions = JDOMException.class)
    public void rejectsExternalDocumentType()
            throws Exception {

        withXml(
            """
            <!DOCTYPE ROOT SYSTEM
                "file:///nonexistent-test.dtd">
            <ROOT/>
            """,
            file -> SecureFirmwareXml.read(file)
        );
    }

    @Test(expectedExceptions = JDOMException.class)
    public void rejectsMalformedXml()
            throws Exception {

        withXml(
            "<ROOT>",
            file -> SecureFirmwareXml.read(file)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsOversizedXml()
            throws Exception {

        withXml(
            " ".repeat(
                SecureFirmwareXml.MAX_XML_BYTES + 1
            ),
            file -> SecureFirmwareXml.read(file)
        );
    }

    @DataProvider(name = "unsafePaths")
    public Object[][] unsafePaths() {

        return new Object[][] {
            {null},
            {""},
            {"../outside.sin"},
            {"boot/../../outside.sin"},
            {"/outside.sin"},
            {"C:/outside.sin"},
            {"boot\\outside.sin"},
            {"file.sin:stream"},
            {"NUL.sin"}
        };
    }

    @Test(
        dataProvider = "unsafePaths",
        expectedExceptions = IOException.class
    )
    public void rejectsUnsafeDeliveryPaths(
            String path) throws Exception {

        SecureFirmwareXml.validateDeliveryPath(path);
    }

    @Test
    public void preservesOriginalArchiveFilename()
            throws Exception {

        assertEquals(
            SecureFirmwareXml.validateDeliveryPath(
                "loader.sinb"
            ),
            "loader.sinb"
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsMissingPartitionPath()
            throws Exception {

        withXml(
            """
            <ROOT>
                <PARTITION_IMAGES>
                    <FILE/>
                </PARTITION_IMAGES>
            </ROOT>
            """,
            file -> new XMLPartitionDelivery(file)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsafePartitionPath()
            throws Exception {

        withXml(
            """
            <ROOT>
                <PARTITION_IMAGES>
                    <FILE PATH="../outside.sin"/>
                </PARTITION_IMAGES>
            </ROOT>
            """,
            file -> new XMLPartitionDelivery(file)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsafeBootPath()
            throws Exception {

        withXml(
            """
            <ROOT SPACE_ID="TEST"
                  VERSION="TEST_123">
                <CONFIG NAME="TEST">
                    <BOOT_CONFIG>
                        <FILE PATH="../outside.ta"/>
                    </BOOT_CONFIG>
                    <BOOT_IMAGES/>
                    <ATTRIBUTES VALUE=""/>
                </CONFIG>
            </ROOT>
            """,
            file -> new XMLBootDelivery(file)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsMissingPartitionImages()
            throws Exception {

        withXml(
            "<ROOT/>",
            file -> new XMLPartitionDelivery(file)
        );
    }

    @Test
    public void acceptsCompleteBootConfiguration()
            throws Exception {

        withXml(
            """
            <ROOT SPACE_ID="TEST" VERSION="TEST_123">
                <CONFIG NAME="TEST-CONFIG">
                    <BOOT_CONFIG>
                        <FILE PATH="boot-config.ta"/>
                    </BOOT_CONFIG>
                    <BOOT_IMAGES>
                        <FILE PATH="appsboot.sin"/>
                        <FILE PATH="other.sin"/>
                    </BOOT_IMAGES>
                    <ATTRIBUTES
                        VALUE="OTP_LOCK_STATUS_1=&quot;1&quot;;IDCODE_1=&quot;0x1234&quot;"/>
                </CONFIG>
            </ROOT>
            """,
            file -> {

                var delivery = new XMLBootDelivery(file);

                assertEquals(
                    delivery.getBootVersion(), "123"
                );

                var configs = delivery.getBootConfigs();

                assertTrue(configs.hasMoreElements());

                var config = configs.nextElement();

                assertEquals(
                    config.getName(), "TEST-CONFIG"
                );

                assertEquals(
                    config.getTA(), "boot-config.ta"
                );

                assertEquals(config.getFileCount(), 2);

                assertEquals(
                    config.getAttribute("OTP_LOCK_STATUS_1"),
                    "1"
                );

                assertEquals(
                    config.getAttribute("IDCODE_1"),
                    "0x1234"
                );

                assertFalse(configs.hasMoreElements());

                assertEquals(
                    new HashSet<>(
                        Collections.list(delivery.getFiles())
                    ),
                    Set.of(
                        "boot-config.ta",
                        "appsboot.sin",
                        "other.sin"
                    )
                );
            }
        );
    }

    @Test
    public void acceptsFirmwareUpdateMetadata()
            throws Exception {

        withXml(
            """
            <UPDATE>
                <NOERASE>system</NOERASE>
                <FACTORY_ONLY>userdata</FACTORY_ONLY>
                <OTHER>ignored</OTHER>
            </UPDATE>
            """,
            file -> {

                var update = new XMLUpdate(file);

                assertEquals(
                    update.getNoErase(),
                    "system,userdata"
                );
            }
        );
    }

    @Test(expectedExceptions = JDOMException.class)
    public void rejectsExternalResourcesInUpdateXml()
            throws Exception {

        withXml(
            """
            <!DOCTYPE UPDATE SYSTEM
                "file:///nonexistent-test.dtd">
            <UPDATE/>
            """,
            file -> new XMLUpdate(file)
        );
    }

    @DataProvider(name = "invalidBootAttributes")
    public Object[][] invalidBootAttributes() {

        return new Object[][] {
            {null},
            {""},
            {" "},
            {"INVALID"},
            {"=VALUE"},
            {"KEY="},
            {"KEY=1;KEY=2"},
            {"KEY=1;;OTHER=2"},
            {"KEY=1;INVALID"}
        };
    }

    @Test(
        dataProvider = "invalidBootAttributes",
        expectedExceptions = IllegalArgumentException.class
    )
    public void rejectsInvalidBootAttributes(String value) {

        var config = new XMLBootConfig("TEST");

        config.setAttributes(value);
    }

    @Test
    public void acceptsTrailingAttributeSeparator() {

        var config = new XMLBootConfig("TEST");

        config.setAttributes(
            "KEY=\"VALUE\";OTHER=\"123\";"
        );

        assertEquals(
            config.getAttribute("KEY"), "VALUE"
        );

        assertEquals(
            config.getAttribute("OTHER"), "123"
        );
    }

    @Test
    public void preservesEqualsSignsInAttributeValues() {

        var config = new XMLBootConfig("TEST");

        config.setAttributes("KEY=VALUE=123");

        assertEquals(
            config.getAttribute("KEY"), "VALUE=123"
        );
    }

    @Test
    public void preservesPreviousAttributesOnFailure() {

        var config = new XMLBootConfig("TEST");

        config.setAttributes("KEY=ORIGINAL");

        try {

            config.setAttributes(
                "KEY=REPLACEMENT;INVALID"
            );

            fail("Expected malformed attribute rejection.");

        } catch (IllegalArgumentException expected) {

            assertEquals(
                config.getAttribute("KEY"), "ORIGINAL"
            );
        }
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsMalformedBootConfigurationXml()
            throws Exception {

        withXml(
            """
            <ROOT SPACE_ID="TEST" VERSION="TEST_123">
                <CONFIG NAME="TEST">
                    <BOOT_CONFIG/>
                    <BOOT_IMAGES/>
                    <ATTRIBUTES VALUE="INVALID"/>
                </CONFIG>
            </ROOT>
            """,
            file -> new XMLBootDelivery(file)
        );
    }

    @Test
    public void acceptsLanguageConfiguration()
            throws Exception {

        withXml(
            """
            <ROOT>
                <EN trigger="English">
                    <MENU trigger="test" name="Test menu"/>
                </EN>
            </ROOT>
            """,
            file -> {

                var xml = new XMLFile(file);

                assertEquals(
                    xml.getLanguages().nextElement(),
                    "English"
                );

                assertEquals(
                    xml.getMenuEntry("EN", "MENU"),
                    "Test menu"
                );
            }
        );
    }

    @Test
    public void acceptsRebrandConfiguration()
            throws Exception {

        withXml(
            """
            <ROOT>
                <DEVICE name="MT11i">
                    <BRAND name="Generic" value="1234"/>
                </DEVICE>
            </ROOT>
            """,
            file -> {

                var xml = new XMLRebrand(file);

                assertEquals(
                    xml.getId("MT11i", "Generic"),
                    "1234"
                );
            }
        );
    }

    @Test
    public void acceptsFirmwareInformation()
            throws Exception {

        withXml(
            """
            <ROOT>
                <model>MT11i</model>
                <swVer>4.0.2.A.0.42</swVer>
                <cda>1254-8478</cda>
            </ROOT>
            """,
            file -> {

                var xml = new XMLFwInfo(file);

                assertEquals(xml.getModel(), "MT11i");

                assertEquals(
                    xml.getVersion(),
                    "4.0.2.A.0.42"
                );

                assertEquals(xml.getCDA(), "1254-8478");
            }
        );
    }

    @DataProvider(name = "remainingJdomParsers")
    public Object[][] remainingJdomParsers() {

        return new Object[][] {
            {"XMLFile"},
            {"XMLRebrand"},
            {"XMLFwInfo"}
        };
    }

    @Test(
        dataProvider = "remainingJdomParsers",
        expectedExceptions = JDOMException.class
    )
    public void remainingParsersRejectDoctype(String parser)
            throws Exception {

        withXml(
            "<!DOCTYPE ROOT><ROOT/>",
            file -> {

                switch (parser) {

                    case "XMLFile":
                        new XMLFile(file);
                        break;

                    case "XMLRebrand":
                        new XMLRebrand(file);
                        break;

                    case "XMLFwInfo":
                        new XMLFwInfo(file);
                        break;

                    default:
                        fail("Unknown parser.");
                }
            }
        );
    }

    @Test
    public void combinesOrdinaryXml()
            throws Exception {

        var combiner = new XmlCombiner();

        try (var input = new ByteArrayInputStream(
                "<ROOT><ITEM/></ROOT>".getBytes(
                    StandardCharsets.UTF_8))) {

            combiner.combine(input);
        }

        var output = new ByteArrayOutputStream();

        combiner.buildDocument(output);

        assertTrue(
            output.toString(StandardCharsets.UTF_8)
                .contains("<ROOT")
        );
    }

    @Test(expectedExceptions = SAXException.class)
    public void combinerRejectsDoctypeFromFile()
            throws Exception {

        withXml(
            "<!DOCTYPE ROOT><ROOT/>",
            file -> {

                var combiner = new XmlCombiner();

                combiner.combine(file.toPath());
            }
        );
    }

    @Test(expectedExceptions = SAXException.class)
    public void combinerRejectsDoctypeFromStream()
            throws Exception {

        var combiner = new XmlCombiner();

        try (var input = new ByteArrayInputStream(
                "<!DOCTYPE ROOT><ROOT/>".getBytes(
                    StandardCharsets.UTF_8))) {

            combiner.combine(input);
        }
    }

    @Test(expectedExceptions = SAXException.class)
    public void suppliedBuilderCannotBypassSecureParsing()
            throws Exception {

        var builder = DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder();

        var combiner = new XmlCombiner(builder);

        try (var input = new ByteArrayInputStream(
                "<!DOCTYPE ROOT><ROOT/>".getBytes(
                    StandardCharsets.UTF_8))) {

            combiner.combine(input);
        }
    }

    @Test(expectedExceptions = IOException.class)
    public void combinerRejectsOversizedInput()
            throws Exception {

        var combiner = new XmlCombiner();

        try (var input = new ByteArrayInputStream(
                new byte[4 * 1024 * 1024 + 1])) {

            combiner.combine(input);
        }
    }

}