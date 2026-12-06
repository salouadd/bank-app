package com.neobank.releaseservice.apk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.neobank.releaseservice.apk.TestApks.Manifest;
import com.neobank.releaseservice.apk.TestApks.SigningKey;
import com.neobank.releaseservice.config.ReleaseProperties;
import com.neobank.releaseservice.exception.InvalidApkException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Contrôle des APK envoyés : seuls les APK du bon package, signés par la clé de confiance, passent. */
class ApkInspectorTest {

    @TempDir
    static Path keys;

    @TempDir
    Path dir;

    private static SigningKey trusted;
    private static SigningKey other;

    @BeforeAll
    static void generateKeys() throws Exception {
        trusted = SigningKey.generate(keys, "trusted");
        other = SigningKey.generate(keys, "other");
    }

    private ApkInspector inspector(boolean allowDebuggable, List<String> trustedSigners) {
        return new ApkInspector(new ReleaseProperties(dir.toString(), "com.neobank.mobile", trustedSigners,
                allowDebuggable, 2));
    }

    private ApkInspector inspector() {
        // Empreinte au format keytool (majuscules, deux-points) : doit être normalisée
        String keytoolFormat = trusted.sha256().toUpperCase().replaceAll("(..)(?!$)", "$1:");
        return inspector(false, List.of(keytoolFormat));
    }

    @Test
    void acceptsApkSignedByTrustedKey() throws Exception {
        Path apk = TestApks.signed(dir, Manifest.valid(42), trusted);

        ApkInfo info = inspector().inspect(apk);

        assertThat(info.packageName()).isEqualTo("com.neobank.mobile");
        assertThat(info.versionCode()).isEqualTo(42);
        assertThat(info.versionName()).isEqualTo("1.0.42");
        assertThat(info.minSdkVersion()).isEqualTo(24);
        assertThat(info.signerCertSha256()).isEqualTo(trusted.sha256());
        assertThat(info.sha256()).hasSize(64).isEqualTo(ApkInspector.sha256(apk));
        assertThat(info.sizeBytes()).isEqualTo(Files.size(apk));
    }

    @Test
    void rejectsFileThatIsNotZip() throws Exception {
        Path fake = Files.writeString(dir.resolve("fake.apk"), "#!/bin/sh\necho pwned\n");

        assertThatThrownBy(() -> inspector().inspect(fake))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("ZIP signature");
    }

    @Test
    void rejectsZipWithoutManifest() throws Exception {
        Path zip = dir.resolve("plain.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry("readme.txt"));
            out.write("hello".getBytes());
            out.closeEntry();
        }

        assertThatThrownBy(() -> inspector().inspect(zip))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("Not a valid APK");
    }

    @Test
    void rejectsOtherPackage() throws Exception {
        Path apk = TestApks.signed(dir, new Manifest("com.evil.app", 5, "1.0", 24, false), trusted);

        assertThatThrownBy(() -> inspector().inspect(apk))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("Unexpected package name: com.evil.app");
    }

    @Test
    void rejectsDebuggableApkUnlessAllowed() throws Exception {
        Path apk = TestApks.signed(dir, new Manifest("com.neobank.mobile", 5, "1.0", 24, true), trusted);

        assertThatThrownBy(() -> inspector().inspect(apk))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("Debuggable");
        assertThat(inspector(true, List.of(trusted.sha256())).inspect(apk).versionCode()).isEqualTo(5);
    }

    @Test
    void rejectsUnsignedApk() throws Exception {
        Path apk = TestApks.unsigned(dir, Manifest.valid(3));

        assertThatThrownBy(() -> inspector().inspect(apk))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("signature");
    }

    @Test
    void rejectsApkSignedByUntrustedKey() throws Exception {
        Path apk = TestApks.signed(dir, Manifest.valid(3), other);

        assertThatThrownBy(() -> inspector().inspect(apk))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("not signed with a trusted certificate");
    }

    @Test
    void rejectsEverythingWhenNoTrustedKeyConfigured() throws Exception {
        Path apk = TestApks.signed(dir, Manifest.valid(3), trusted);

        assertThatThrownBy(() -> inspector(false, List.of()).inspect(apk))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("not signed with a trusted certificate");
    }

    @Test
    void rejectsApkModifiedAfterSigning() throws Exception {
        Path apk = TestApks.signed(dir, Manifest.valid(3), trusted);
        TestApks.tamper(apk);

        assertThatThrownBy(() -> inspector().inspect(apk))
                .isInstanceOf(InvalidApkException.class).hasMessageContaining("signature");
    }

    @Test
    void unsafeVersionNameFallsBackToVersionCode() throws Exception {
        Path apk = TestApks.signed(dir, new Manifest("com.neobank.mobile", 7, "../../etc\r\nX: y", 24, false), trusted);

        assertThat(inspector().inspect(apk).versionName()).isEqualTo("7");
    }
}
