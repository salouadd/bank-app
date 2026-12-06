package com.neobank.releaseservice.release;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "app_release")
public class AppRelease {

    @Id
    private UUID id;

    @Column(name = "package_name", nullable = false)
    private String packageName;

    @Column(name = "version_code", nullable = false, unique = true)
    private long versionCode;

    @Column(name = "version_name", nullable = false, length = 50)
    private String versionName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReleaseChannel channel;

    @Column(name = "min_sdk_version", nullable = false)
    private int minSdkVersion;

    @Column(name = "storage_key", nullable = false, unique = true, length = 64)
    private String storageKey;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "signer_cert_sha256", nullable = false, length = 64)
    private String signerCertSha256;

    @Column(name = "release_notes", length = 5000)
    private String releaseNotes;

    @Column(nullable = false)
    private boolean mandatory;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReleaseStatus status;

    @Column(name = "uploaded_by")
    private UUID uploadedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected AppRelease() {
    }

    public AppRelease(String packageName, long versionCode, String versionName, ReleaseChannel channel,
                      int minSdkVersion, String storageKey, long sizeBytes, String sha256, String signerCertSha256,
                      String releaseNotes, boolean mandatory, UUID uploadedBy, Instant now) {
        this.id = UUID.randomUUID();
        this.packageName = packageName;
        this.versionCode = versionCode;
        this.versionName = versionName;
        this.channel = channel;
        this.minSdkVersion = minSdkVersion;
        this.storageKey = storageKey;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
        this.signerCertSha256 = signerCertSha256;
        this.releaseNotes = releaseNotes;
        this.mandatory = mandatory;
        this.status = ReleaseStatus.DRAFT;
        this.uploadedBy = uploadedBy;
        this.createdAt = now;
    }

    /** @return false si la transition est interdite */
    public boolean publish(Instant now) {
        if (status != ReleaseStatus.DRAFT) {
            return false;
        }
        status = ReleaseStatus.PUBLISHED;
        publishedAt = now;
        return true;
    }

    /** @return false si la version est déjà révoquée */
    public boolean revoke(Instant now) {
        if (status == ReleaseStatus.REVOKED) {
            return false;
        }
        status = ReleaseStatus.REVOKED;
        revokedAt = now;
        return true;
    }

    public UUID getId() { return id; }
    public String getPackageName() { return packageName; }
    public long getVersionCode() { return versionCode; }
    public String getVersionName() { return versionName; }
    public ReleaseChannel getChannel() { return channel; }
    public int getMinSdkVersion() { return minSdkVersion; }
    public String getStorageKey() { return storageKey; }
    public long getSizeBytes() { return sizeBytes; }
    public String getSha256() { return sha256; }
    public String getSignerCertSha256() { return signerCertSha256; }
    public String getReleaseNotes() { return releaseNotes; }
    public boolean isMandatory() { return mandatory; }
    public ReleaseStatus getStatus() { return status; }
    public UUID getUploadedBy() { return uploadedBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPublishedAt() { return publishedAt; }
    public Instant getRevokedAt() { return revokedAt; }
}
