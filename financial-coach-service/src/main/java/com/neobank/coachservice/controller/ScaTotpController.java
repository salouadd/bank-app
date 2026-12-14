package com.neobank.coachservice.controller;

import com.neobank.coachservice.dto.ScaDTOs.TotpCodeRequest;
import com.neobank.coachservice.dto.ScaDTOs.TotpEnrollmentResponse;
import com.neobank.coachservice.dto.ScaDTOs.TotpStatusResponse;
import com.neobank.coachservice.sca.ScaProviderUnavailableException;
import com.neobank.coachservice.sca.totp.TotpService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.neobank.coachservice.security.JwtPrincipalUtils.userId;

/**
 * Double authentification par application d'authentification (TOTP).
 * Sans SCA_TOTP_ENABLED, le statut répond available=false et les autres routes 503.
 */
@RestController
@RequestMapping("/api/v1/coach/sca/totp")
public class ScaTotpController {

    private final ObjectProvider<TotpService> totpService;

    public ScaTotpController(ObjectProvider<TotpService> totpService) {
        this.totpService = totpService;
    }

    @GetMapping
    public TotpStatusResponse status(@AuthenticationPrincipal Jwt jwt) {
        TotpService service = totpService.getIfAvailable();
        return service == null ? new TotpStatusResponse(false, false, false) : service.status(userId(jwt));
    }

    /** Le secret n'est renvoyé qu'ici : réponse marquée no-store pour qu'aucun cache ne le garde. */
    @PostMapping("/enroll")
    public ResponseEntity<TotpEnrollmentResponse> enroll(@AuthenticationPrincipal Jwt jwt) {
        // "sub" = e-mail : sert seulement de libellé dans l'application d'authentification
        TotpEnrollmentResponse response = required().startEnrollment(userId(jwt), jwt.getSubject());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    @PostMapping("/confirm")
    public TotpStatusResponse confirm(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TotpCodeRequest request) {
        return required().confirmEnrollment(userId(jwt), request.code());
    }

    @PostMapping("/disable")
    public TotpStatusResponse disable(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TotpCodeRequest request) {
        return required().disable(userId(jwt), request.code());
    }

    private TotpService required() {
        TotpService service = totpService.getIfAvailable();
        if (service == null) {
            throw new ScaProviderUnavailableException();
        }
        return service;
    }
}
