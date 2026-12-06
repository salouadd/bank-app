package com.neobank.releaseservice.apk;

import com.android.apksig.ApkSigner;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Fabrique de vrais APK pour les tests, sans SDK Android : manifeste au format XML binaire d'Android (AXML),
 * fichier ZIP, puis signature v2 avec apksig.
 */
public final class TestApks {

    private static final String ANDROID_NS = "http://schemas.android.com/apk/res/android";
    private static final int ATTR_VERSION_CODE = 0x0101021b;
    private static final int ATTR_VERSION_NAME = 0x0101021c;
    private static final int ATTR_MIN_SDK = 0x0101020c;
    private static final int ATTR_DEBUGGABLE = 0x0101000f;

    /** Contenu de classes.dex : une longue suite de 'A' qu'un test peut modifier pour casser la signature. */
    static final byte[] DEX = dex();

    private TestApks() {
    }

    /** Clé de signature générée par keytool (fourni avec tout JDK). */
    public record SigningKey(PrivateKey privateKey, X509Certificate certificate) {

        public String sha256() {
            return ApkInspector.certificateSha256(certificate);
        }

        public static SigningKey generate(Path dir, String alias) throws Exception {
            Path keystore = dir.resolve(alias + ".p12");
            String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
            Process process = new ProcessBuilder(keytool, "-genkeypair", "-keystore", keystore.toString(),
                    "-storetype", "PKCS12", "-storepass", "changeit", "-keypass", "changeit", "-alias", alias,
                    "-keyalg", "RSA", "-keysize", "2048", "-validity", "365", "-dname", "CN=" + alias)
                    .redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.waitFor() != 0) {
                throw new IllegalStateException("keytool failed: " + output);
            }
            KeyStore store = KeyStore.getInstance("PKCS12");
            try (InputStream in = Files.newInputStream(keystore)) {
                store.load(in, "changeit".toCharArray());
            }
            return new SigningKey((PrivateKey) store.getKey(alias, "changeit".toCharArray()),
                    (X509Certificate) store.getCertificate(alias));
        }
    }

    /** Description du manifeste à générer. */
    public record Manifest(String packageName, long versionCode, String versionName, int minSdk, boolean debuggable) {

        public static Manifest valid(long versionCode) {
            return new Manifest("com.neobank.mobile", versionCode, "1.0." + versionCode, 24, false);
        }
    }

    /** APK non signé. */
    public static Path unsigned(Path dir, Manifest manifest) throws IOException {
        Path apk = Files.createTempFile(dir, "unsigned-", ".apk");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(apk))) {
            zip.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            zip.write(axml(manifest));
            zip.closeEntry();
            ZipEntry dex = new ZipEntry("classes.dex");
            dex.setMethod(ZipEntry.STORED);
            dex.setSize(DEX.length);
            CRC32 crc = new CRC32();
            crc.update(DEX);
            dex.setCrc(crc.getValue());
            zip.putNextEntry(dex);
            zip.write(DEX);
            zip.closeEntry();
        }
        return apk;
    }

    /** APK signé (schéma v2 seulement). */
    public static Path signed(Path dir, Manifest manifest, SigningKey key) throws Exception {
        Path input = unsigned(dir, manifest);
        Path output = Files.createTempFile(dir, "signed-", ".apk");
        ApkSigner.SignerConfig signer = new ApkSigner.SignerConfig.Builder(
                "neobank", key.privateKey(), List.of(key.certificate())).build();
        new ApkSigner.Builder(List.of(signer))
                .setInputApk(input.toFile())
                .setOutputApk(output.toFile())
                .setV1SigningEnabled(false)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(false)
                .build()
                .sign();
        return output;
    }

    /** Modifie un octet au milieu de classes.dex (dans la zone couverte par la signature). */
    public static void tamper(Path apk) throws IOException {
        byte[] bytes = Files.readAllBytes(apk);
        byte[] marker = Arrays.copyOfRange(DEX, 100, 132);
        for (int i = 0; i + marker.length <= bytes.length; i++) {
            if (Arrays.equals(bytes, i, i + marker.length, marker, 0, marker.length)) {
                bytes[i + 10] = 'B';
                Files.write(apk, bytes);
                return;
            }
        }
        throw new IllegalStateException("classes.dex not found in APK");
    }

    private static byte[] dex() {
        byte[] dex = new byte[4096];
        Arrays.fill(dex, (byte) 'A');
        System.arraycopy("dex\n035\0".getBytes(StandardCharsets.ISO_8859_1), 0, dex, 0, 8);
        return dex;
    }

    // ------------------------------------------------------------------ XML binaire Android (AXML)

    static byte[] axml(Manifest m) {
        // Les noms d'attributs Android d'abord : ce sont eux que la table de ressources associe à leur identifiant.
        List<String> strings = new ArrayList<>(List.of("versionCode", "versionName", "minSdkVersion", "debuggable",
                "android", ANDROID_NS, "manifest", "package", m.packageName(), m.versionName(), "uses-sdk",
                "application"));
        int[] resourceIds = {ATTR_VERSION_CODE, ATTR_VERSION_NAME, ATTR_MIN_SDK, ATTR_DEBUGGABLE};
        int sVersionCode = 0, sVersionName = 1, sMinSdk = 2, sDebuggable = 3, sPrefix = 4, sUri = 5, sManifest = 6,
                sPackage = 7, sPackageValue = 8, sVersionNameValue = 9, sUsesSdk = 10, sApplication = 11;

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(stringPool(strings));
        body.writeBytes(resourceMap(resourceIds));
        body.writeBytes(namespace(0x0100, sPrefix, sUri));
        body.writeBytes(startElement(sManifest,
                attr(-1, sPackage, 0x03, sPackageValue, sPackageValue),
                attr(sUri, sVersionCode, 0x10, -1, (int) m.versionCode()),
                attr(sUri, sVersionName, 0x03, sVersionNameValue, sVersionNameValue)));
        body.writeBytes(startElement(sUsesSdk, attr(sUri, sMinSdk, 0x10, -1, m.minSdk())));
        body.writeBytes(endElement(sUsesSdk));
        body.writeBytes(m.debuggable()
                ? startElement(sApplication, attr(sUri, sDebuggable, 0x12, -1, -1))
                : startElement(sApplication));
        body.writeBytes(endElement(sApplication));
        body.writeBytes(endElement(sManifest));
        body.writeBytes(namespace(0x0101, sPrefix, sUri));

        byte[] content = body.toByteArray();
        ByteBuffer out = le(8 + content.length);
        out.putShort((short) 0x0003).putShort((short) 8).putInt(8 + content.length).put(content);
        return out.array();
    }

    private static byte[] stringPool(List<String> strings) {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offsets = new int[strings.size()];
        for (int i = 0; i < strings.size(); i++) {
            offsets[i] = data.size();
            String s = strings.get(i);
            ByteBuffer entry = le(2 + s.length() * 2 + 2);
            entry.putShort((short) s.length());
            for (char c : s.toCharArray()) {
                entry.putChar(c);
            }
            entry.putShort((short) 0);
            data.writeBytes(entry.array());
        }
        while (data.size() % 4 != 0) {
            data.write(0);
        }
        int headerSize = 28;
        int stringsStart = headerSize + 4 * strings.size();
        int size = stringsStart + data.size();
        ByteBuffer out = le(size);
        out.putShort((short) 0x0001).putShort((short) headerSize).putInt(size)
                .putInt(strings.size()).putInt(0).putInt(0).putInt(stringsStart).putInt(0);
        for (int offset : offsets) {
            out.putInt(offset);
        }
        out.put(data.toByteArray());
        return out.array();
    }

    private static byte[] resourceMap(int[] ids) {
        ByteBuffer out = le(8 + 4 * ids.length);
        out.putShort((short) 0x0180).putShort((short) 8).putInt(8 + 4 * ids.length);
        for (int id : ids) {
            out.putInt(id);
        }
        return out.array();
    }

    private static byte[] namespace(int type, int prefix, int uri) {
        ByteBuffer out = le(24);
        nodeHeader(out, type, 24);
        out.putInt(prefix).putInt(uri);
        return out.array();
    }

    private static byte[] attr(int ns, int name, int dataType, int rawValue, int data) {
        ByteBuffer out = le(20);
        out.putInt(ns).putInt(name).putInt(rawValue)
                .putShort((short) 8).put((byte) 0).put((byte) dataType).putInt(data);
        return out.array();
    }

    private static byte[] startElement(int name, byte[]... attributes) {
        int size = 16 + 20 + 20 * attributes.length;
        ByteBuffer out = le(size);
        nodeHeader(out, 0x0102, size);
        out.putInt(-1).putInt(name)
                .putShort((short) 20).putShort((short) 20).putShort((short) attributes.length)
                .putShort((short) 0).putShort((short) 0).putShort((short) 0);
        for (byte[] attribute : attributes) {
            out.put(attribute);
        }
        return out.array();
    }

    private static byte[] endElement(int name) {
        ByteBuffer out = le(24);
        nodeHeader(out, 0x0103, 24);
        out.putInt(-1).putInt(name);
        return out.array();
    }

    private static void nodeHeader(ByteBuffer out, int type, int size) {
        out.putShort((short) type).putShort((short) 16).putInt(size).putInt(1).putInt(-1);
    }

    private static ByteBuffer le(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }
}
