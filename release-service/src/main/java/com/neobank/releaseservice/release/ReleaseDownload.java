package com.neobank.releaseservice.release;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Une ligne par téléchargement (traçabilité). */
@Entity
@Table(name = "release_download")
public class ReleaseDownload {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "release_id", nullable = false)
    private UUID releaseId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "client_ip", length = 45)
    private String clientIp;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "downloaded_at", nullable = false)
    private Instant downloadedAt;

    protected ReleaseDownload() {
    }

    public ReleaseDownload(UUID releaseId, UUID userId, String clientIp, String userAgent, Instant downloadedAt) {
        this.releaseId = releaseId;
        this.userId = userId;
        this.clientIp = truncate(clientIp, 45);
        this.userAgent = truncate(userAgent, 255);
        this.downloadedAt = downloadedAt;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    public UUID getReleaseId() { return releaseId; }
    public UUID getUserId() { return userId; }
}
