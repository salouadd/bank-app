package com.neobank.releaseservice.apk;

import com.android.apksig.ApkVerifier;
import com.android.apksig.apk.ApkFormatException;
import com.android.apksig.apk.ApkUtils;
import com.android.apksig.internal.apk.AndroidBinXmlParser;
import com.android.apksig.util.DataSource;
import com.android.apksig.util.DataSources;
import com.neobank.releaseservice.config.ReleaseProperties;
import com.neobank.releaseservice.exception.InvalidApkException;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Contrôle d'un APK envoyé par un admin, AVANT qu'il soit enregistré. On ne fait confiance ni au nom du fichier
 * ni au {@code Content-Type} : tout est lu dans le fichier lui-même.
 *
 * <ol>
 *   <li>Début de fichier ZIP ({@code PK\3\4}).</li>
 *   <li>Manifeste binaire : package attendu, {@code versionCode} > 0, pas {@code debuggable}.</li>
 *   <li>Signature valide (apksig, la bibliothèque d'Android), schéma v2 ou plus, par un certificat de confiance.
 *       Un APK modifié après signature, ou signé par une autre clé, est refusé.</li>
 *   <li>SHA-256 du fichier.</li>
 * </ol>
 */
@Component
public class ApkInspector {

    private static final Logger log = LoggerFactory.getLogger(ApkInspector.class);

    private static final byte[] ZIP_MAGIC = {'P', 'K', 3, 4};
    /** android:versionName (ressource du framework Android). */
    private static final int VERSION_NAME_ATTR_ID = 0x0101021c;
    /** versionName affichable, et sûr dans un nom de fichier ou un en-tête HTTP. */
    private static final Pattern SAFE_VERSION_NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._+-]{0,49}$");

    private final ReleaseProperties properties;

    public ApkInspector(ReleaseProperties properties) {
        this.properties = properties;
        if (properties.trustedSignerSha256().isEmpty()) {
            log.warn("No trusted APK signing certificate configured (RELEASE_TRUSTED_SIGNER_SHA256): every upload will be refused");
        }
    }

    public ApkInfo inspect(Path apk) {
        try {
            checkZipMagic(apk);
            long size = Files.size(apk);
            try (RandomAccessFile file = new RandomAccessFile(apk.toFile(), "r")) {
                DataSource source = DataSources.asDataSource(file);
                ByteBuffer manifest = ApkUtils.getAndroidManifest(source);

                String packageName = ApkUtils.getPackageNameFromBinaryAndroidManifest(manifest.duplicate());
                if (!properties.packageName().equals(packageName)) {
                    throw new InvalidApkException("Unexpected package name: " + safe(packageName)
                            + " (expected " + properties.packageName() + ")");
                }
                long versionCode = ApkUtils.getLongVersionCodeFromBinaryAndroidManifest(manifest.duplicate());
                if (versionCode <= 0) {
                    throw new InvalidApkException("versionCode must be positive");
                }
                int minSdk = ApkUtils.getMinSdkVersionFromBinaryAndroidManifest(manifest.duplicate());
                if (!properties.allowDebuggable() && ApkUtils.getDebuggableFromBinaryAndroidManifest(manifest.duplicate())) {
                    throw new InvalidApkException("Debuggable APKs are not accepted");
                }
                String versionName = readVersionName(manifest.duplicate());
                if (versionName == null || !SAFE_VERSION_NAME.matcher(versionName).matches()) {
                    versionName = Long.toString(versionCode);
                }

                String signer = verifySignature(source);
                return new ApkInfo(packageName, versionCode, versionName, minSdk, signer, sha256(apk), size);
            }
        } catch (ApkFormatException | AndroidBinXmlParser.XmlParserException e) {
            throw new InvalidApkException("Not a valid APK: " + e.getClass().getSimpleName());
        } catch (IOException e) {
            throw new InvalidApkException("APK could not be read");
        }
    }

    private void checkZipMagic(Path apk) throws IOException {
        byte[] head = new byte[ZIP_MAGIC.length];
        int read;
        try (InputStream in = Files.newInputStream(apk)) {
            read = in.readNBytes(head, 0, head.length);
        }
        if (read != head.length || !java.util.Arrays.equals(head, ZIP_MAGIC)) {
            throw new InvalidApkException("File is not an APK (ZIP signature missing)");
        }
    }

    private String verifySignature(DataSource source) {
        ApkVerifier.Result result;
        try {
            result = new ApkVerifier.Builder(source).build().verify();
        } catch (Exception e) {
            throw new InvalidApkException("APK signature could not be verified");
        }
        if (!result.isVerified()) {
            throw new InvalidApkException("APK signature is invalid or missing");
        }
        boolean strongScheme = result.isVerifiedUsingV3Scheme() || result.isVerifiedUsingV31Scheme()
                || (properties.minSignatureScheme() <= 2 && result.isVerifiedUsingV2Scheme());
        if (!strongScheme) {
            throw new InvalidApkException("APK must be signed with signature scheme v" + properties.minSignatureScheme() + " or later");
        }
        List<X509Certificate> certificates = result.getSignerCertificates();
        if (certificates.size() != 1) {
            throw new InvalidApkException("APK must have exactly one signer");
        }
        String fingerprint = certificateSha256(certificates.getFirst());
        if (!properties.trustedSignerSha256().contains(fingerprint)) {
            throw new InvalidApkException("APK is not signed with a trusted certificate (SHA-256 " + fingerprint + ")");
        }
        return fingerprint;
    }

    /** android:versionName de l'élément racine {@code <manifest>} ; null s'il est absent ou est une référence. */
    static String readVersionName(ByteBuffer manifest) throws AndroidBinXmlParser.XmlParserException {
        AndroidBinXmlParser parser = new AndroidBinXmlParser(manifest);
        for (int event = parser.getEventType(); event != AndroidBinXmlParser.EVENT_END_DOCUMENT; event = parser.next()) {
            if (event == AndroidBinXmlParser.EVENT_START_ELEMENT && parser.getDepth() == 1
                    && "manifest".equals(parser.getName()) && parser.getNamespace().isEmpty()) {
                for (int i = 0; i < parser.getAttributeCount(); i++) {
                    if (parser.getAttributeNameResourceId(i) == VERSION_NAME_ATTR_ID
                            && parser.getAttributeValueType(i) == AndroidBinXmlParser.VALUE_TYPE_STRING) {
                        return parser.getAttributeStringValue(i);
                    }
                }
                return null;
            }
        }
        return null;
    }

    static String certificateSha256(X509Certificate certificate) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
        } catch (CertificateEncodingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) {
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Le package vient du fichier envoyé : on le borne avant de le renvoyer dans un message. */
    private static String safe(String value) {
        if (value == null) {
            return "<none>";
        }
        String cleaned = value.replaceAll("[^A-Za-z0-9._]", "?");
        return cleaned.length() > 100 ? cleaned.substring(0, 100) + "..." : cleaned;
    }
}
