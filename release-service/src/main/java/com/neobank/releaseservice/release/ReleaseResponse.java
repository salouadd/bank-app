package com.neobank.releaseservice.release;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/**
 * Une version de l'app. {@code status}, {@code uploadedBy} et {@code downloadCount} ne sont renvoyés qu'aux ADMIN
 * (absents du JSON sinon).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReleaseResponse(
        UUID id,
        String packageName,
        String versionName,
        long versionCode,
        ReleaseChannel channel,
        int minSdkVersion,
        long sizeBytes,
        String sha256,
        String signerCertSha256,
        String releaseNotes,
        boolean mandatory,
        Instant createdAt,
        Instant publishedAt,
        ReleaseStatus status,
        UUID uploadedBy,
        Long downloadCount) {

    public static ReleaseResponse forUser(AppRelease r) {
        return new ReleaseResponse(r.getId(), r.getPackageName(), r.getVersionName(), r.getVersionCode(),
                r.getChannel(), r.getMinSdkVersion(), r.getSizeBytes(), r.getSha256(), r.getSignerCertSha256(),
                r.getReleaseNotes(), r.isMandatory(), r.getCreatedAt(), r.getPublishedAt(), null, null, null);
    }

    public static ReleaseResponse forAdmin(AppRelease r, long downloadCount) {
        return new ReleaseResponse(r.getId(), r.getPackageName(), r.getVersionName(), r.getVersionCode(),
                r.getChannel(), r.getMinSdkVersion(), r.getSizeBytes(), r.getSha256(), r.getSignerCertSha256(),
                r.getReleaseNotes(), r.isMandatory(), r.getCreatedAt(), r.getPublishedAt(), r.getStatus(),
                r.getUploadedBy(), downloadCount);
    }
}
