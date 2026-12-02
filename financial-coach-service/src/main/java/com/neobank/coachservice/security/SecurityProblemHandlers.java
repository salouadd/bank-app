package com.neobank.coachservice.security;

import com.neobank.coachservice.monitoring.SecurityMonitoringMetrics;
import com.neobank.coachservice.web.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * Réponses 401 et 403 au format commun {@code {code, message, traceId}} (CONTRAT.md §8), comptées dans les
 * métriques de sécurité.
 */
@Component
public class SecurityProblemHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final SecurityMonitoringMetrics metrics;

    public SecurityProblemHandlers(SecurityMonitoringMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    public void commence(
            HttpServletRequest request,
            HttpServletResponse response,
            org.springframework.security.core.AuthenticationException authException) throws IOException {
        metrics.authenticationFailure("unauthorized");
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        ApiError.write(response, 401, "UNAUTHORIZED",
                "Une authentification valide est nécessaire pour accéder à cette ressource.");
    }

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        metrics.authenticationFailure("forbidden");
        ApiError.write(response, 403, "FORBIDDEN",
                "Vous ne disposez pas des droits nécessaires pour accéder à cette ressource.");
    }
}
