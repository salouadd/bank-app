package com.example.notificationservice.web;

import org.springframework.http.HttpHeaders;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Réponses 401 et 403 de Spring Security au format commun {@link ApiError} (CONTRAT.md §8),
 * au lieu d'un corps vide.
 */
public final class SecurityErrors {

    private SecurityErrors() {
    }

    /** 401 : JWT (ou identifiants) absent, invalide ou expiré. */
    public static AuthenticationEntryPoint unauthorized() {
        return (request, response, exception) -> {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            ApiError.write(response, 401, "UNAUTHORIZED", "Authentication required");
        };
    }

    /** 403 : authentifié, mais rôle insuffisant. */
    public static AccessDeniedHandler forbidden() {
        return (request, response, exception) -> ApiError.write(response, 403, "FORBIDDEN", "Access denied");
    }
}
