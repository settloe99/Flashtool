package org.flashtool.flashsystem;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;

import org.testng.annotations.Test;

import static org.testng.Assert.*;

public class SinCertificateInspectorTest {

    // Synthetic certificate generated solely for testing.
    // It is not a Sony certificate or a trusted signing key.

    private static final byte[] CERTIFICATE =
        Base64.getMimeDecoder().decode("""
            MIIBsDCCARmgAwIBAgIBATANBgkqhkiG9w0BAQsFADAeMRwwGgYDVQQDDBNGbGFz
            aHRvb2wgVGVzdCBPbmx5MB4XDTIwMDEwMTAwMDAwMFoXDTQwMDEwMTAwMDAwMFow
            HjEcMBoGA1UEAwwTRmxhc2h0b29sIFRlc3QgT25seTCBnzANBgkqhkiG9w0BAQEF
            AAOBjQAwgYkCgYEAmeVeSFilDq3AjZbWHrMMDY5DGymraDgN5e8u6/9EdM5AB0wM
            LHF5IsEec+2Zm1VcsNy0tcc89ucc+iU8E2Grw+bah9i/2C7XVpQAtsIRtvRY0vvo
            7AxtvFLsJxr732wisMMpg9IMvohcjgjZd1YumCwkWEOCkfcJktl5Q4CrI20CAwEA
            ATANBgkqhkiG9w0BAQsFAAOBgQANVULckEg2P4QjpieHshlO8JDc9qSmeBrKPXDN
            Gvs4smeoEEz/UAG/q9+RjGQWb66JCcZl8pacVDeUZtUxsMUgqTKWTn0yWfMOBZWw
            Xw92/DhHdnX8VkzzbsZhgrLH5pt2qS+yHhFIzvDmZxnlfZdyBVf7LdAG+1j1asbe
            6duqcQ==
            """);

    static byte[] certificateFixture() {
        return CERTIFICATE.clone();
    }

    private byte[] createHeader() {

        int certificateLength =
            6 + CERTIFICATE.length + 3 + 128;

        int headerLength = 19 + certificateLength;

        ByteBuffer buffer =
            ByteBuffer.allocate(headerLength);

        buffer.put(0, (byte) 1);

        buffer.putInt(2, headerLength);
        buffer.putInt(11, 0);

        buffer.position(15);

        buffer.putInt(certificateLength);

        buffer.putShort((short) 1);

        buffer.putShort(
            (short) (CERTIFICATE.length + 2)
        );

        buffer.putShort(
            (short) CERTIFICATE.length
        );

        buffer.put(CERTIFICATE);

        buffer.put((byte) 1);
        buffer.putShort((short) 128);

        // Placeholder signature, deliberately not valid.
        buffer.put(new byte[128]);

        return buffer.array();
    }

    private SinCertificateInspector.CertificateInfo inspect(
            byte[] header) throws IOException {

        return SinCertificateInspector.inspect(
            new ByteArrayInputStream(header)
        );
    }

    @Test
    public void readsCertificateMetadata() throws Exception {

        var result = inspect(createHeader());

        assertEquals(
            result.subject(),
            "CN=Flashtool Test Only"
        );

        assertEquals(
            result.issuer(),
            "CN=Flashtool Test Only"
        );

        assertEquals(result.serialNumber(), "1");

        assertEquals(
            result.validFrom(),
            Instant.parse("2020-01-01T00:00:00Z")
        );

        assertEquals(
            result.validUntil(),
            Instant.parse("2040-01-01T00:00:00Z")
        );

        assertEquals(result.publicKeyAlgorithm(), "RSA");
        assertEquals(result.publicKeyBits(), 1024);

        assertEquals(
            result.certificateSignatureAlgorithm(),
            "SHA256withRSA"
        );

        assertEquals(
            result.sha256Fingerprint(),
            "07453d876aaad36e669be88bc9041913afb8f8d796250b134c62572cfb1420f9"
        );

        assertEquals(
            result.firmwareSignatureLength(), 128
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsUnsupportedSinVersion()
            throws Exception {

        byte[] header = createHeader();

        header[0] = 2;

        inspect(header);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTruncatedHeader()
            throws Exception {

        inspect(new byte[10]);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsOversizedHeader()
            throws Exception {

        byte[] header = createHeader();

        ByteBuffer.wrap(header).putInt(
            2, 2 * 1024 * 1024
        );

        inspect(header);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidHashTableLength()
            throws Exception {

        byte[] header = createHeader();

        ByteBuffer.wrap(header).putInt(11, -1);

        inspect(header);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidCertificateLength()
            throws Exception {

        byte[] header = createHeader();

        ByteBuffer.wrap(header).putInt(
            15, Integer.MAX_VALUE
        );

        inspect(header);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsTruncatedCertificate()
            throws Exception {

        byte[] header = createHeader();

        inspect(
            Arrays.copyOf(header, header.length - 10)
        );
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidStructureType()
            throws Exception {

        byte[] header = createHeader();

        ByteBuffer.wrap(header).putShort(
            19, (short) 2
        );

        inspect(header);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidDerLength()
            throws Exception {

        byte[] header = createHeader();

        ByteBuffer.wrap(header).putShort(
            23, (short) 32767
        );

        inspect(header);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidDerCertificate()
            throws Exception {

        byte[] header = createHeader();

        header[25] = 0;

        inspect(header);
    }

    @Test(expectedExceptions = IOException.class)
    public void rejectsInvalidSignatureLength()
            throws Exception {

        byte[] header = createHeader();

        int offset = 26 + CERTIFICATE.length;

        ByteBuffer.wrap(header).putShort(
            offset, (short) 127
        );

        inspect(header);
    }
}