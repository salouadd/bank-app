package com.neobank.releaseservice.release;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.neobank.releaseservice.config.SecurityConfig;
import com.neobank.releaseservice.exception.GlobalExceptionHandler;
import com.neobank.releaseservice.exception.InvalidApkException;
import com.neobank.releaseservice.exception.ReleaseNotFoundException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Qui peut appeler quelle route (CONTRAT.md §4.8). */
@WebMvcTest(controllers = ReleaseController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "security.jwt.jwks-uri=http://127.0.0.1:1/.well-known/jwks.json",
        "security.jwt.issuer=identity-service",
        "security.jwt.audience=neobank-api"
})
class ReleaseAccessControlWebTest {

    private static final UUID ADMIN_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ReleaseService service;

    private static JwtRequestPostProcessor user() {
        return jwt().jwt(j -> j.claim("userId", USER_ID.toString()).claim("role", "ROLE_USER"))
                .authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static JwtRequestPostProcessor admin() {
        return jwt().jwt(j -> j.claim("userId", ADMIN_ID.toString()).claim("role", "ROLE_ADMIN"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static MockMultipartFile apk() {
        return new MockMultipartFile("file", "app.apk", "application/vnd.android.package-archive", new byte[]{1});
    }

    private static AppRelease published() {
        AppRelease r = new AppRelease("com.neobank.mobile", 3, "1.0.3", ReleaseChannel.STABLE, 24,
                "apks/" + UUID.randomUUID() + ".apk", 3, "c".repeat(64), "a".repeat(64), null, false, null, Instant.now());
        r.publish(Instant.now());
        return r;
    }

    @Test
    void checkUpdateIsPublic() throws Exception {
        when(service.checkUpdate(5, ReleaseChannel.STABLE)).thenReturn(new UpdateCheckResponse(false, false, null));

        mvc.perform(get("/releases/check-update").param("versionCode", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updateAvailable").value(false));
    }

    @Test
    void checkUpdateRejectsNegativeVersionCode() throws Exception {
        mvc.perform(get("/releases/check-update").param("versionCode", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    void anonymousCannotReadLatestOrDownload() throws Exception {
        mvc.perform(get("/releases/latest")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/releases/{id}/download", UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    void userCannotUseAdminRoutes() throws Exception {
        mvc.perform(multipart("/releases").file(apk()).with(user())).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/releases").with(user())).andExpect(status().isForbidden());
        mvc.perform(patch("/releases/{id}/publish", UUID.randomUUID()).with(user())).andExpect(status().isForbidden());
        mvc.perform(patch("/releases/{id}/revoke", UUID.randomUUID()).with(user())).andExpect(status().isForbidden());
    }

    @Test
    void tokenWithoutKnownRoleGetsNothing() throws Exception {
        mvc.perform(get("/releases/latest").with(jwt())).andExpect(status().isForbidden());
    }

    @Test
    void adminUploadsWithUserIdFromJwt() throws Exception {
        when(service.upload(any(), eq(ReleaseChannel.BETA), eq("notes"), eq(true), eq(ADMIN_ID)))
                .thenReturn(ReleaseResponse.forAdmin(published(), 0));

        mvc.perform(multipart("/releases").file(apk()).param("channel", "BETA").param("releaseNotes", "notes")
                        .param("mandatory", "true").with(admin()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.downloadCount").value(0));
    }

    @Test
    void invalidApkIs422() throws Exception {
        when(service.upload(any(), any(), isNull(), anyBoolean(), any())).thenThrow(new InvalidApkException("bad signature"));

        mvc.perform(multipart("/releases").file(apk()).with(admin()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_APK"))
                .andExpect(jsonPath("$.message").value("bad signature"));
    }

    @Test
    void adminListsReleases() throws Exception {
        when(service.listAll()).thenReturn(List.of(ReleaseResponse.forAdmin(published(), 7)));

        mvc.perform(get("/releases").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].downloadCount").value(7));
    }

    @Test
    void userGetsLatestWithoutAdminFields() throws Exception {
        when(service.latest(ReleaseChannel.STABLE)).thenReturn(ReleaseResponse.forUser(published()));

        mvc.perform(get("/releases/latest").with(user()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.versionName").value("1.0.3"))
                .andExpect(jsonPath("$.status").doesNotExist())
                .andExpect(jsonPath("$.downloadCount").doesNotExist());
    }

    @Test
    void userDownloadsPublishedApk() throws Exception {
        AppRelease release = published();
        when(service.download(eq(release.getId()), eq(false), eq(USER_ID), any(), any()))
                .thenReturn(new ReleaseService.Download(release, new ByteArrayResource(new byte[]{1, 2, 3})));

        mvc.perform(get("/releases/{id}/download", release.getId()).with(user()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/vnd.android.package-archive"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"neobank-1.0.3.apk\""))
                .andExpect(header().string("X-Checksum-SHA256", "c".repeat(64)))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void adminDownloadIsFlaggedPrivileged() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.download(eq(id), eq(true), eq(ADMIN_ID), any(), any())).thenThrow(new ReleaseNotFoundException("x"));

        mvc.perform(get("/releases/{id}/download", id).with(admin())).andExpect(status().isNotFound());
        verify(service).download(eq(id), eq(true), eq(ADMIN_ID), any(), any());
    }

    @Test
    void unknownRoutesAreDenied() throws Exception {
        mvc.perform(get("/releases/{id}", UUID.randomUUID()).with(admin())).andExpect(status().isForbidden());
    }
}
