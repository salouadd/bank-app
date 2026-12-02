package com.neobank.coachservice.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

public final class JwtPrincipalUtils {

    private JwtPrincipalUtils() {
    }

    /**
     * Identifiant de l'utilisateur = claim "userId" (UUID), seule clé d'identité commune (CONTRAT.md §2).
     * Le claim "sub" contient l'email chez Identity : il ne sert jamais d'identifiant.
     */
    public static UUID userId(Jwt jwt) {
        String userId = jwt.getClaimAsString("userId");
        if (userId != null && !userId.isBlank()) {
            return UUID.fromString(userId);
        }

        throw new IllegalArgumentException("JWT does not contain a valid user identifier");
    }
}
