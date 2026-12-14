package com.neobank.coachservice.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Double authentification par application (TOTP), routes /api/v1/coach/sca/totp. */
public final class ScaDTOs {

    private ScaDTOs() {
    }

    /**
     * @param available la double authentification par application est proposée par ce serveur
     * @param enabled   elle est active pour cet utilisateur
     * @param pending   un enrôlement a été commencé mais pas encore confirmé
     */
    public record TotpStatusResponse(boolean available, boolean enabled, boolean pending) {
    }

    /**
     * Renvoyé une seule fois, au début de l'enrôlement : jamais relisible ensuite.
     * @param secret     clé Base32, pour une saisie manuelle dans l'application
     * @param otpauthUri à afficher en QR code (ou à ouvrir sur le téléphone)
     */
    public record TotpEnrollmentResponse(String secret, String otpauthUri) {
    }

    public record TotpCodeRequest(
            @NotBlank(message = "Le code est obligatoire")
            @Pattern(regexp = "[0-9]{6}", message = "Le code doit comporter exactement 6 chiffres")
            String code) {
    }
}
