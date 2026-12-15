package com.banking.corebanking.kyc;

import com.banking.corebanking.exception.ResourceNotFoundException;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Règle KYC : un compte bancaire n'est ouvert que pour un client dont l'identité a été vérifiée
 * (statut {@code ACTIVE} dans Identity, qui y passe quand l'admin valide une pièce).
 *
 * <p>Identity est la seule source de vérité : on lui demande le statut à chaque ouverture, avec le JWT de l'admin
 * qui fait la demande (route {@code GET /users/admin/{id}}, réservée aux admins). Pas de JWT (compte Basic de
 * back-office) = refus ; Identity injoignable = refus (503). Jamais d'ouverture « par défaut ».
 */
@Component
public class CustomerKycGuard {

    static final String KYC_VERIFIED_STATUS = "ACTIVE";
    private static final Logger log = LoggerFactory.getLogger(CustomerKycGuard.class);

    private final RestClient identity;

    public CustomerKycGuard(@Qualifier("identityRestClient") RestClient identity) {
        this.identity = identity;
    }

    public void requireVerified(UUID customerId) {
        String token = currentJwt();
        Map<String, Object> user;
        try {
            user = identity.get()
                    .uri("/users/admin/{id}", customerId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new ResourceNotFoundException("Customer not found: " + customerId);
            }
            if (e.getStatusCode() == HttpStatus.FORBIDDEN || e.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                throw new AccessDeniedException("Identity refused the KYC check for this caller");
            }
            log.warn("KYC check: unexpected answer from Identity ({})", e.getStatusCode());
            throw new IdentityUnavailableException("Identity refused the KYC check", e);
        } catch (RestClientException e) {
            log.warn("KYC check: Identity unreachable ({})", e.getClass().getSimpleName());
            throw new IdentityUnavailableException("Identity is unreachable: KYC cannot be checked", e);
        }
        if (user == null || !KYC_VERIFIED_STATUS.equals(user.get("status"))) {
            throw new KycRequiredException();
        }
    }

    private static String currentJwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            return jwt.getToken().getTokenValue();
        }
        throw new AccessDeniedException("Opening an account requires an administrator JWT (KYC check by Identity)");
    }
}
