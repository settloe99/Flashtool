package org.flashtool.flashsystem;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.GeneralSecurityException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.HexFormat;

public final class SinCertificateInspector {

    private static final int MAX_HEADER_SIZE =
        1024 * 1024;

    private static final int MAX_CERTIFICATE_SIZE =
        64 * 1024;

    private SinCertificateInspector() {
    }

    public record CertificateInfo(
        String subject,
        String issuer,
        String serialNumber,
        Instant validFrom,
        Instant validUntil,
        String publicKeyAlgorithm,
        int publicKeyBits,
        String certificateSignatureAlgorithm,
        String sha256Fingerprint,
        int firmwareSignatureLength
    ) {
    }

    public static CertificateInfo inspect(InputStream source)
            throws IOException {

        DataInputStream input = new DataInputStream(source);

        byte[] prefix = input.readNBytes(15);

        require(
            prefix.length == 15,
            "Incomplete SIN header."
        );

        require(
            prefix[0] == 1,
            "Unsupported SIN certificate format."
        );

        ByteBuffer header = ByteBuffer.wrap(prefix);

        int headerLength = header.getInt(2);
        int hashLength = header.getInt(11);

        require(
            headerLength >= 19
                && headerLength <= MAX_HEADER_SIZE,
            "Invalid SIN header length."
        );

        require(
            hashLength >= 0
                && 19L + hashLength <= headerLength,
            "Invalid SIN hash table length."
        );

        input.skipNBytes(hashLength);

        int certificateLength = input.readInt();

        require(
            certificateLength > 0
                && certificateLength <= MAX_CERTIFICATE_SIZE
                && 19L + hashLength + certificateLength
                    <= headerLength,
            "Invalid SIN certificate length."
        );

        byte[] certificateData =
            input.readNBytes(certificateLength);

        require(
            certificateData.length == certificateLength,
            "Incomplete SIN certificate data."
        );

        return parseCertificate(certificateData);
    }

    private static CertificateInfo parseCertificate(
            byte[] data) throws IOException {

        require(
            data.length >= 9,
            "Incomplete Sony certificate structure."
        );

        ByteBuffer buffer = ByteBuffer.wrap(data);

        int structureType =
            Short.toUnsignedInt(buffer.getShort());

        int structureLength =
            Short.toUnsignedInt(buffer.getShort());

        int derLength =
            Short.toUnsignedInt(buffer.getShort());

        require(
            structureType == 1,
            "Unsupported Sony certificate structure."
        );

        require(
            derLength > 0
                && structureLength == derLength + 2
                && 9L + derLength <= data.length,
            "Invalid DER certificate length."
        );

        byte[] der = new byte[derLength];

        buffer.get(der);

        int signatureType =
            Byte.toUnsignedInt(buffer.get());

        int signatureLength =
            Short.toUnsignedInt(buffer.getShort());

        require(
            signatureType == 1
                && signatureLength == 128
                && buffer.remaining() == signatureLength,
            "Unsupported firmware signature structure."
        );

        try {

            CertificateFactory factory =
                CertificateFactory.getInstance("X.509");

            ByteArrayInputStream certificateInput =
                new ByteArrayInputStream(der);

            X509Certificate certificate =
                (X509Certificate) factory.generateCertificate(
                    certificateInput
                );

            require(
                certificateInput.available() == 0,
                "Unexpected trailing certificate data."
            );

            require(
                certificate.getPublicKey()
                    instanceof RSAPublicKey,
                "Unsupported certificate public key."
            );

            RSAPublicKey publicKey =
                (RSAPublicKey) certificate.getPublicKey();

            int keyBits =
                publicKey.getModulus().bitLength();

            require(
                keyBits == 1024,
                "Unsupported RSA public key length."
            );

            String fingerprint = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256")
                    .digest(der)
            );

            return new CertificateInfo(
                certificate.getSubjectX500Principal().getName(),
                certificate.getIssuerX500Principal().getName(),
                certificate.getSerialNumber().toString(16),
                certificate.getNotBefore().toInstant(),
                certificate.getNotAfter().toInstant(),
                certificate.getPublicKey().getAlgorithm(),
                keyBits,
                certificate.getSigAlgName(),
                fingerprint,
                signatureLength
            );

        } catch (GeneralSecurityException ex) {

            throw new IOException(
                "Unable to decode embedded X.509 certificate.",
                ex
            );
        }
    }

    private static void require(
            boolean condition,
            String message) throws IOException {

        if (!condition) {
            throw new IOException(message);
        }
    }
}