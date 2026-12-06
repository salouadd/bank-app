package com.neobank.releaseservice.release;

import com.neobank.releaseservice.apk.ApkInfo;
import com.neobank.releaseservice.apk.ApkInspector;
import com.neobank.releaseservice.exception.InvalidApkException;
import com.neobank.releaseservice.exception.ReleaseConflictException;
import com.neobank.releaseservice.exception.ReleaseNotFoundException;
import com.neobank.releaseservice.storage.ApkStorage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ReleaseService {

    private static final Logger log = LoggerFactory.getLogger(ReleaseService.class);

    private final AppReleaseRepository releases;
    private final ReleaseDownloadRepository downloads;
    private final ApkInspector inspector;
    private final ApkStorage storage;
    private final Clock clock;

    public ReleaseService(AppReleaseRepository releases, ReleaseDownloadRepository downloads, ApkInspector inspector,
                          ApkStorage storage, Clock clock) {
        this.releases = releases;
        this.downloads = downloads;
        this.inspector = inspector;
        this.storage = storage;
        this.clock = clock;
    }

    /**
     * Envoi d'un APK par un ADMIN : contrôlé entièrement (voir {@link ApkInspector}) avant d'être rangé, puis
     * enregistré en DRAFT. En cas d'échec, aucun fichier ne reste sur le disque.
     */
    @Transactional
    public ReleaseResponse upload(MultipartFile file, ReleaseChannel channel, String releaseNotes, boolean mandatory,
                                  UUID uploadedBy) {
        if (file == null || file.isEmpty()) {
            throw new InvalidApkException("APK file is required");
        }
        checkReadableText(releaseNotes);
        Path temp = null;
        String storageKey = null;
        try {
            temp = storage.newTempFile();
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
            }
            ApkInfo info = inspector.inspect(temp);

            Long latestCode = releases.findMaxVersionCode();
            long max = latestCode == null ? 0 : latestCode;
            if (info.versionCode() <= max) {
                throw new ReleaseConflictException("versionCode " + info.versionCode()
                        + " must be greater than the latest uploaded versionCode (" + max + ")");
            }

            storageKey = storage.store(temp);
            temp = null;
            AppRelease release = new AppRelease(info.packageName(), info.versionCode(), info.versionName(), channel,
                    info.minSdkVersion(), storageKey, info.sizeBytes(), info.sha256(), info.signerCertSha256(),
                    blankToNull(releaseNotes), mandatory, uploadedBy, Instant.now(clock));
            releases.saveAndFlush(release);
            log.info("APK uploaded: release={} versionCode={} versionName={} sha256={} by={}",
                    release.getId(), info.versionCode(), info.versionName(), info.sha256(), uploadedBy);
            return ReleaseResponse.forAdmin(release, 0);
        } catch (IOException e) {
            cleanup(temp, storageKey);
            throw new UncheckedIOException("APK could not be stored", e);
        } catch (RuntimeException e) {
            cleanup(temp, storageKey);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<ReleaseResponse> listAll() {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : downloads.countByRelease()) {
            counts.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return releases.findAllByOrderByVersionCodeDesc().stream()
                .map(r -> ReleaseResponse.forAdmin(r, counts.getOrDefault(r.getId(), 0L)))
                .toList();
    }

    @Transactional
    public ReleaseResponse publish(UUID id) {
        AppRelease release = find(id);
        if (!release.publish(Instant.now(clock))) {
            throw new ReleaseConflictException("Only a DRAFT release can be published (current: " + release.getStatus() + ")");
        }
        log.info("Release published: release={} versionCode={}", id, release.getVersionCode());
        return ReleaseResponse.forAdmin(release, 0);
    }

    @Transactional
    public ReleaseResponse revoke(UUID id) {
        AppRelease release = find(id);
        if (!release.revoke(Instant.now(clock))) {
            throw new ReleaseConflictException("Release is already revoked");
        }
        log.info("Release revoked: release={} versionCode={}", id, release.getVersionCode());
        return ReleaseResponse.forAdmin(release, 0);
    }

    @Transactional(readOnly = true)
    public ReleaseResponse latest(ReleaseChannel channel) {
        return releases.findFirstByStatusAndChannelInOrderByVersionCodeDesc(ReleaseStatus.PUBLISHED, visible(channel))
                .map(ReleaseResponse::forUser)
                .orElseThrow(() -> new ReleaseNotFoundException("No published release"));
    }

    @Transactional(readOnly = true)
    public UpdateCheckResponse checkUpdate(long installedVersionCode, ReleaseChannel channel) {
        Set<ReleaseChannel> channels = visible(channel);
        AppRelease latest = releases.findFirstByStatusAndChannelInOrderByVersionCodeDesc(ReleaseStatus.PUBLISHED, channels)
                .orElse(null);
        if (latest == null) {
            return new UpdateCheckResponse(false, false, null);
        }
        boolean available = latest.getVersionCode() > installedVersionCode;
        boolean mandatory = available && releases.existsByStatusAndChannelInAndMandatoryTrueAndVersionCodeGreaterThan(
                ReleaseStatus.PUBLISHED, channels, installedVersionCode);
        return new UpdateCheckResponse(available, mandatory, ReleaseResponse.forUser(latest));
    }

    /**
     * Téléchargement. Un USER n'obtient qu'une version PUBLISHED (sinon 404, comme si elle n'existait pas) ;
     * un ADMIN peut aussi récupérer un brouillon pour le tester avant publication.
     */
    @Transactional
    public Download download(UUID id, boolean privileged, UUID userId, String clientIp, String userAgent) {
        AppRelease release = releases.findById(id)
                .filter(r -> privileged ? r.getStatus() != ReleaseStatus.REVOKED : r.getStatus() == ReleaseStatus.PUBLISHED)
                .orElseThrow(() -> new ReleaseNotFoundException("Release not found: " + id));
        Resource file;
        try {
            file = storage.load(release.getStorageKey());
        } catch (IOException e) {
            log.error("APK file missing for release {} ({})", id, release.getStorageKey(), e);
            throw new ReleaseNotFoundException("Release not found: " + id);
        }
        downloads.save(new ReleaseDownload(id, userId, clientIp, userAgent, Instant.now(clock)));
        return new Download(release, file);
    }

    public record Download(AppRelease release, Resource file) {
    }

    private AppRelease find(UUID id) {
        return releases.findById(id).orElseThrow(() -> new ReleaseNotFoundException("Release not found: " + id));
    }

    private static Set<ReleaseChannel> visible(ReleaseChannel channel) {
        return channel == ReleaseChannel.BETA ? EnumSet.allOf(ReleaseChannel.class) : EnumSet.of(ReleaseChannel.STABLE);
    }

    private void cleanup(Path temp, String storageKey) {
        if (temp != null) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException e) {
                log.warn("Could not delete temporary upload {}", temp, e);
            }
        }
        if (storageKey != null) {
            storage.delete(storageKey);
        }
    }

    /**
     * Un texte qui n'arrive pas en UTF-8 est décodé avec des caractères de remplacement (U+FFFD) : on le refuse
     * (400) plutôt que d'enregistrer, puis d'afficher à tous les clients, des notes de version abîmées.
     */
    static void checkReadableText(String value) {
        if (value != null && value.indexOf('�') >= 0) {
            throw new IllegalArgumentException("releaseNotes must be valid UTF-8 text");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
