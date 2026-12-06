package com.neobank.releaseservice.release;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Routes de release-service (CONTRAT.md §4.8). Le gateway expose {@code /api/releases/**} et retire {@code /api}.
 * Les droits par route sont dans {@link com.neobank.releaseservice.config.SecurityConfig}.
 */
@RestController
@RequestMapping("/releases")
public class ReleaseController {

    static final MediaType APK = MediaType.parseMediaType("application/vnd.android.package-archive");

    private final ReleaseService service;

    public ReleaseController(ReleaseService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReleaseResponse upload(@RequestPart("file") MultipartFile file,
                                  @RequestParam(defaultValue = "STABLE") ReleaseChannel channel,
                                  @RequestParam(required = false) @Size(max = 5000) String releaseNotes,
                                  @RequestParam(defaultValue = "false") boolean mandatory,
                                  Authentication authentication) {
        return service.upload(file, channel, releaseNotes, mandatory, userId(authentication));
    }

    @GetMapping
    public List<ReleaseResponse> list() {
        return service.listAll();
    }

    @PatchMapping("/{id}/publish")
    public ReleaseResponse publish(@PathVariable UUID id) {
        return service.publish(id);
    }

    @PatchMapping("/{id}/revoke")
    public ReleaseResponse revoke(@PathVariable UUID id) {
        return service.revoke(id);
    }

    @GetMapping("/latest")
    public ReleaseResponse latest(@RequestParam(defaultValue = "STABLE") ReleaseChannel channel) {
        return service.latest(channel);
    }

    @GetMapping("/check-update")
    public UpdateCheckResponse checkUpdate(@RequestParam @Min(0) long versionCode,
                                           @RequestParam(defaultValue = "STABLE") ReleaseChannel channel) {
        return service.checkUpdate(versionCode, channel);
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable UUID id, Authentication authentication,
                                             HttpServletRequest request) {
        boolean admin = authentication.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        ReleaseService.Download download = service.download(id, admin, userId(authentication),
                request.getRemoteAddr(), request.getHeader(HttpHeaders.USER_AGENT));
        AppRelease release = download.release();
        return ResponseEntity.ok()
                .contentType(APK)
                .contentLength(release.getSizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("neobank-" + release.getVersionName() + ".apk").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("X-Checksum-SHA256", release.getSha256())
                .cacheControl(CacheControl.noStore())
                .body(download.file());
    }

    /** Claim "userId" du JWT (CONTRAT.md §2), null s'il manque ou n'est pas un UUID. */
    static UUID userId(Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwt) {
            String value = jwt.getToken().getClaimAsString("userId");
            try {
                return value == null ? null : UUID.fromString(value);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return null;
    }
}
