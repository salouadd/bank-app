package com.digitalbank.payments.security;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

/**
 * L'utilisateur qui appelle : son {@code userId} (claim du JWT, seul identifiant commun, CONTRAT.md §2) et
 * son JWT, retransmis tel quel à Core Banking pour que celui-ci vérifie lui aussi la propriété des comptes.
 */
public record Caller(UUID userId, String token) {

    public static Caller from(Jwt jwt) {
        String userId = jwt.getClaimAsString("userId");
        try {
            return new Caller(UUID.fromString(userId), jwt.getTokenValue());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token without a valid userId claim");
        }
    }

    /** Statut du compte utilisateur une fois le KYC validé (claim "status" du JWT émis par Identity). */
    static final String KYC_VERIFIED_STATUS = "ACTIVE";

    /**
     * Comme {@link #from(Jwt)}, pour les opérations qui engagent de l'argent (virements, bénéficiaires) :
     * refusées tant que le KYC n'est pas validé. Claim absent = refus. Le JWT dure 15 min : après validation
     * du KYC, l'accès s'ouvre au plus tard à la reconnexion suivante.
     */
    public static Caller verified(Jwt jwt) {
        Caller caller = from(jwt);
        if (!KYC_VERIFIED_STATUS.equals(jwt.getClaimAsString("status"))) {
            throw new KycRequiredException();
        }
        return caller;
    }

    @Override
    public String toString() {
        return "Caller[userId=" + userId + "]";   // jamais le JWT dans les logs
    }
}
