package com.neobank.releaseservice.config;

import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Réglages de release-service (préfixe {@code release}).
 *
 * @param storageRoot           dossier des APK (volume Docker {@code apk_data})
 * @param packageName           seul package Android accepté
 * @param trustedSignerSha256   empreintes SHA-256 des certificats de signature acceptés (hexadécimal, ":" toléré).
 *                              Liste vide = AUCUN envoi accepté (sécurisé par défaut)
 * @param allowDebuggable       accepter un APK {@code android:debuggable="true"} (jamais en production)
 * @param minSignatureScheme    schéma de signature minimal exigé (2 ou 3) : le schéma v1 seul (JAR) est trop faible
 */
@ConfigurationProperties(prefix = "release")
public record ReleaseProperties(
        String storageRoot,
        String packageName,
        List<String> trustedSignerSha256,
        boolean allowDebuggable,
        int minSignatureScheme) {

    public ReleaseProperties {
        if (storageRoot == null || storageRoot.isBlank()) {
            throw new IllegalArgumentException("release.storage-root is required");
        }
        if (packageName == null || packageName.isBlank()) {
            throw new IllegalArgumentException("release.package-name is required");
        }
        trustedSignerSha256 = trustedSignerSha256 == null ? List.of() : trustedSignerSha256.stream()
                .map(ReleaseProperties::normalizeFingerprint)
                .filter(s -> !s.isEmpty())
                .toList();
        if (minSignatureScheme < 2 || minSignatureScheme > 3) {
            throw new IllegalArgumentException("release.min-signature-scheme must be 2 or 3");
        }
    }

    /** "AB:cd:..." → "abcd..." */
    public static String normalizeFingerprint(String value) {
        return value == null ? "" : value.replace(":", "").replace(" ", "").trim().toLowerCase(Locale.ROOT);
    }
}
