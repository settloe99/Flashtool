package org.flashtool.flashsystem;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class FirmwareBuildPropertiesTest {

    private FirmwareBuildProperties read(String content)
            throws IOException {

        return FirmwareBuildProperties.read(
            new ByteArrayInputStream(
                content.getBytes(StandardCharsets.UTF_8)
            )
        );
    }

    @Test
    public void readsFirmwareProperties() throws Exception {

        FirmwareBuildProperties properties = read(
            "ro.product.model=TEST-MODEL\n"
            + "ro.product.device=TEST-DEVICE\n"
            + "ro.product.name=TEST-PRODUCT\n"
            + "ro.build.version.release=2.3.4\n"
            + "ro.build.display.id=TEST-BUILD\n"
            + "ro.build.fingerprint=test/fingerprint\n"
        );

        assertEquals(properties.getModel(), "TEST-MODEL");
        assertEquals(properties.getDevice(), "TEST-DEVICE");
        assertEquals(properties.getProductName(), "TEST-PRODUCT");
        assertEquals(properties.getAndroidVersion(), "2.3.4");
        assertEquals(properties.getBuildNumber(), "TEST-BUILD");
        assertEquals(properties.getFingerprint(), "test/fingerprint");
    }

    @Test
    public void ignoresCommentsAndUnrelatedProperties()
            throws Exception {

        FirmwareBuildProperties properties = read(
            "# Android build properties\n"
            + "\n"
            + "ro.unrelated.property=ignored\n"
            + "ro.product.model=TEST-MODEL\n"
        );

        assertEquals(properties.getModel(), "TEST-MODEL");
        assertEquals(properties.getProperties().size(), 1);
    }

    @Test
    public void handlesMissingProperties() throws Exception {

        FirmwareBuildProperties properties = read("");

        assertNull(properties.getModel());
        assertNull(properties.getBuildNumber());
        assertTrue(properties.getProperties().isEmpty());
    }

    @Test
    public void acceptsIdenticalDuplicateProperties()
            throws Exception {

        FirmwareBuildProperties properties = read(
            "ro.product.model=TEST-MODEL\n"
            + "ro.product.model=TEST-MODEL\n"
        );

        assertEquals(properties.getModel(), "TEST-MODEL");
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsConflictingProperties()
            throws Exception {

        read(
            "ro.product.model=MODEL-A\n"
            + "ro.product.model=MODEL-B\n"
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsOversizedProperties()
            throws Exception {

        FirmwareBuildProperties.read(
            new ByteArrayInputStream(
                new byte[256 * 1024 + 1]
            )
        );
    }
}