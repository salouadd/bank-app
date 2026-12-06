package com.neobank.releaseservice.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.neobank.releaseservice.apk.ApkInfo;
import com.neobank.releaseservice.apk.ApkInspector;
import com.neobank.releaseservice.config.ReleaseProperties;
import com.neobank.releaseservice.exception.InvalidApkException;
import com.neobank.releaseservice.exception.ReleaseConflictException;
import com.neobank.releaseservice.exception.ReleaseNotFoundException;
import com.neobank.releaseservice.storage.LocalApkStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class ReleaseServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @TempDir
    Path root;

    private AppReleaseRepository releases;
    private ReleaseDownloadRepository downloads;
    private ApkInspector inspector;
    private LocalApkStorage storage;
    private ReleaseService service;

    @BeforeEach
    void setUp() {
        releases = mock(AppReleaseRepository.class);
        downloads = mock(ReleaseDownloadRepository.class);
        inspector = mock(ApkInspector.class);
        storage = new LocalApkStorage(new ReleaseProperties(root.toString(), "com.neobank.mobile", List.of(), false, 2));
        service = new ReleaseService(releases, downloads, inspector, storage, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static MockMultipartFile apkFile() {
        return new MockMultipartFile("file", "app.apk", "application/octet-stream", new byte[]{'P', 'K', 3, 4, 1});
    }

    private static ApkInfo info(long versionCode) {
        return new ApkInfo("com.neobank.mobile", versionCode, "1.0." + versionCode, 24, "a".repeat(64), "b".repeat(64), 5);
    }

    private static AppRelease release(long versionCode, ReleaseChannel channel, boolean mandatory) {
        return new AppRelease("com.neobank.mobile", versionCode, "1.0." + versionCode, channel, 24,
                "apks/" + UUID.randomUUID() + ".apk", 5, "b".repeat(64), "a".repeat(64), null, mandatory, null, NOW);
    }

    private long filesIn(String sub) throws IOException {
        try (Stream<Path> files = Files.list(root.resolve(sub))) {
            return files.count();
        }
    }

    @Test
    void uploadStoresDraft() throws Exception {
        when(inspector.inspect(any())).thenReturn(info(10));
        when(releases.findMaxVersionCode()).thenReturn(9L);
        UUID admin = UUID.randomUUID();

        ReleaseResponse response = service.upload(apkFile(), ReleaseChannel.STABLE, "  Corrections  ", true, admin);

        assertThat(response.status()).isEqualTo(ReleaseStatus.DRAFT);
        assertThat(response.versionCode()).isEqualTo(10);
        assertThat(response.releaseNotes()).isEqualTo("Corrections");
        assertThat(response.mandatory()).isTrue();
        assertThat(response.uploadedBy()).isEqualTo(admin);
        assertThat(filesIn("apks")).isEqualTo(1);
        assertThat(filesIn("tmp")).isZero();
    }

    @Test
    void uploadRefusesVersionCodeNotGreaterThanLatestAndLeavesNoFile() throws Exception {
        when(inspector.inspect(any())).thenReturn(info(9));
        when(releases.findMaxVersionCode()).thenReturn(9L);

        assertThatThrownBy(() -> service.upload(apkFile(), ReleaseChannel.STABLE, null, false, null))
                .isInstanceOf(ReleaseConflictException.class).hasMessageContaining("must be greater");
        assertThat(filesIn("apks")).isZero();
        assertThat(filesIn("tmp")).isZero();
        verify(releases, never()).saveAndFlush(any());
    }

    @Test
    void invalidApkLeavesNoFile() throws Exception {
        when(inspector.inspect(any())).thenThrow(new InvalidApkException("bad"));

        assertThatThrownBy(() -> service.upload(apkFile(), ReleaseChannel.STABLE, null, false, null))
                .isInstanceOf(InvalidApkException.class);
        assertThat(filesIn("apks")).isZero();
        assertThat(filesIn("tmp")).isZero();
    }

    @Test
    void databaseFailureRemovesStoredFile() throws Exception {
        when(inspector.inspect(any())).thenReturn(info(10));
        when(releases.saveAndFlush(any())).thenThrow(new org.springframework.dao.DataIntegrityViolationException("dup"));

        assertThatThrownBy(() -> service.upload(apkFile(), ReleaseChannel.STABLE, null, false, null))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(filesIn("apks")).isZero();
    }

    @Test
    void notesThatWereNotUtf8AreRejectedBeforeAnythingIsStored() throws Exception {
        assertThatThrownBy(() -> service.upload(apkFile(), ReleaseChannel.STABLE, "Premi�re version", false, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("UTF-8");
        assertThat(filesIn("tmp")).isZero();
        verify(inspector, never()).inspect(any());
        // Les accents corrects passent
        when(inspector.inspect(any())).thenReturn(info(10));
        assertThat(service.upload(apkFile(), ReleaseChannel.STABLE, "Première version « test » 🎉", false, null)
                .releaseNotes()).isEqualTo("Première version « test » 🎉");
    }

    @Test
    void emptyFileIsRejected() {
        MockMultipartFile empty = new MockMultipartFile("file", "app.apk", null, new byte[0]);

        assertThatThrownBy(() -> service.upload(empty, ReleaseChannel.STABLE, null, false, null))
                .isInstanceOf(InvalidApkException.class);
    }

    @Test
    void statusTransitions() {
        AppRelease release = release(10, ReleaseChannel.STABLE, false);
        when(releases.findById(release.getId())).thenReturn(Optional.of(release));

        assertThat(service.publish(release.getId()).status()).isEqualTo(ReleaseStatus.PUBLISHED);
        assertThat(release.getPublishedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> service.publish(release.getId())).isInstanceOf(ReleaseConflictException.class);

        assertThat(service.revoke(release.getId()).status()).isEqualTo(ReleaseStatus.REVOKED);
        assertThatThrownBy(() -> service.revoke(release.getId())).isInstanceOf(ReleaseConflictException.class);
        assertThatThrownBy(() -> service.publish(release.getId())).isInstanceOf(ReleaseConflictException.class);
    }

    @Test
    void unknownReleaseIs404() {
        UUID id = UUID.randomUUID();
        when(releases.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.publish(id)).isInstanceOf(ReleaseNotFoundException.class);
    }

    @Test
    void checkUpdateReportsMandatoryWhenAnySkippedVersionIsMandatory() {
        AppRelease latest = release(12, ReleaseChannel.STABLE, false);
        when(releases.findFirstByStatusAndChannelInOrderByVersionCodeDesc(ReleaseStatus.PUBLISHED,
                EnumSet.of(ReleaseChannel.STABLE))).thenReturn(Optional.of(latest));
        when(releases.existsByStatusAndChannelInAndMandatoryTrueAndVersionCodeGreaterThan(
                eq(ReleaseStatus.PUBLISHED), eq(EnumSet.of(ReleaseChannel.STABLE)), eq(10L))).thenReturn(true);

        UpdateCheckResponse response = service.checkUpdate(10, ReleaseChannel.STABLE);

        assertThat(response.updateAvailable()).isTrue();
        assertThat(response.mandatory()).isTrue();
        assertThat(response.latest().versionCode()).isEqualTo(12);
        assertThat(response.latest().status()).isNull();   // vue utilisateur : pas de champs d'admin
    }

    @Test
    void checkUpdateWhenUpToDate() {
        AppRelease latest = release(12, ReleaseChannel.STABLE, true);
        when(releases.findFirstByStatusAndChannelInOrderByVersionCodeDesc(any(), any())).thenReturn(Optional.of(latest));

        UpdateCheckResponse response = service.checkUpdate(12, ReleaseChannel.STABLE);

        assertThat(response.updateAvailable()).isFalse();
        assertThat(response.mandatory()).isFalse();
        verify(releases, never()).existsByStatusAndChannelInAndMandatoryTrueAndVersionCodeGreaterThan(any(), any(), anyLong());
    }

    @Test
    void betaChannelAlsoSeesStableReleases() {
        when(releases.findFirstByStatusAndChannelInOrderByVersionCodeDesc(any(), any())).thenReturn(Optional.empty());

        assertThat(service.checkUpdate(1, ReleaseChannel.BETA).updateAvailable()).isFalse();
        verify(releases).findFirstByStatusAndChannelInOrderByVersionCodeDesc(ReleaseStatus.PUBLISHED,
                EnumSet.allOf(ReleaseChannel.class));
    }

    @Test
    void userCannotDownloadDraftButAdminCan() throws Exception {
        when(inspector.inspect(any())).thenReturn(info(10));
        ReleaseResponse uploaded = service.upload(apkFile(), ReleaseChannel.STABLE, null, false, null);
        org.mockito.ArgumentCaptor<AppRelease> saved = org.mockito.ArgumentCaptor.forClass(AppRelease.class);
        verify(releases).saveAndFlush(saved.capture());
        AppRelease draft = saved.getValue();
        when(releases.findById(uploaded.id())).thenReturn(Optional.of(draft));
        UUID user = UUID.randomUUID();

        assertThatThrownBy(() -> service.download(uploaded.id(), false, user, "10.0.0.1", "ua"))
                .isInstanceOf(ReleaseNotFoundException.class);
        verify(downloads, never()).save(any());

        assertThat(service.download(uploaded.id(), true, user, "10.0.0.1", "ua").file().exists()).isTrue();

        draft.publish(NOW);
        ReleaseService.Download download = service.download(uploaded.id(), false, user, "10.0.0.1", "ua");
        assertThat(download.file().contentLength()).isEqualTo(5);
        verify(downloads, org.mockito.Mockito.times(2)).save(any());

        draft.revoke(NOW);
        assertThatThrownBy(() -> service.download(uploaded.id(), true, user, "10.0.0.1", "ua"))
                .isInstanceOf(ReleaseNotFoundException.class);
    }
}
