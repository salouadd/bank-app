package com.neobank.releaseservice.apk;

/**
 * Ce qu'on a lu et vérifié dans un APK.
 *
 * @param signerCertSha256 empreinte SHA-256 (hexadécimal minuscule) du certificat de signature
 * @param sha256           empreinte SHA-256 du fichier entier, à afficher aux utilisateurs pour vérification
 */
public record ApkInfo(
        String packageName,
        long versionCode,
        String versionName,
        int minSdkVersion,
        String signerCertSha256,
        String sha256,
        long sizeBytes) {
}
