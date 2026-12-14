package com.neobank.coachservice.exception;

import com.neobank.coachservice.monitoring.SecurityMonitoringMetrics;
import com.neobank.coachservice.sca.ScaProviderUnavailableException;
import com.neobank.coachservice.web.ApiError;
import com.neobank.coachservice.web.CommonErrorHandler;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;

/**
 * Erreurs métier du Coach, au format commun {@code {code, message, traceId}} (CONTRAT.md §8).
 * Les erreurs techniques (validation des DTO, en-tête ou paramètre manquant, 404 de route, 405, 415, 500...)
 * sont traitées par {@link CommonErrorHandler}, consulté après celui-ci.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private final SecurityMonitoringMetrics metrics;

    public GlobalExceptionHandler() {
        this.metrics = null;
    }

    @Autowired
    public GlobalExceptionHandler(SecurityMonitoringMetrics metrics) {
        this.metrics = metrics;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException ex) {
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                "Un ou plusieurs paramètres de la requête sont hors limites.");
    }

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(EntityNotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "La ressource demandée est introuvable ou inaccessible.");
    }

    /** Message générique : le détail d'une IllegalArgumentException interne ne doit pas fuiter. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException ex) {
        return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST",
                "La requête ne peut pas être traitée avec les valeurs fournies.");
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> handleIllegalState(IllegalStateException ex) {
        return error(HttpStatus.CONFLICT, "CONFLICT",
                "L’opération est incompatible avec l’état actuel de la ressource.");
    }

    @ExceptionHandler(RequestRateLimitExceededException.class)
    public ResponseEntity<ApiError> handleRateLimitExceeded(RequestRateLimitExceededException ex) {
        if (metrics != null) {
            metrics.rateLimitExceeded("salary-detection".equals(ex.getOperation()) ? "salary_detection" : "ai_analysis");
        }
        return error(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                "La limite d’utilisation de cette opération est atteinte. Réessayez plus tard.");
    }

    @ExceptionHandler(AiConsentRequiredException.class)
    public ResponseEntity<ApiError> handleAiConsentRequired(AiConsentRequiredException ex) {
        return error(HttpStatus.FORBIDDEN, "AI_CONSENT_REQUIRED",
                "Le consentement au traitement IA doit être actif pour cette opération.");
    }

    @ExceptionHandler(ScaVerificationFailedException.class)
    public ResponseEntity<ApiError> handleScaVerificationFailed(ScaVerificationFailedException ex) {
        incrementSca("rejected");
        return error(HttpStatus.BAD_REQUEST, "SCA_VERIFICATION_FAILED", ex.getMessage());
    }

    @ExceptionHandler(ScaChallengeExpiredException.class)
    public ResponseEntity<ApiError> handleScaChallengeExpired(ScaChallengeExpiredException ex) {
        incrementSca("expired");
        return error(HttpStatus.GONE, "SCA_CHALLENGE_EXPIRED", ex.getMessage());
    }

    @ExceptionHandler(ScaAttemptsExceededException.class)
    public ResponseEntity<ApiError> handleScaAttemptsExceeded(ScaAttemptsExceededException ex) {
        incrementSca("attempts_exceeded");
        return error(HttpStatus.TOO_MANY_REQUESTS, "SCA_ATTEMPTS_EXCEEDED", ex.getMessage());
    }

    @ExceptionHandler(ScaEnrollmentRequiredException.class)
    public ResponseEntity<ApiError> handleScaEnrollmentRequired(ScaEnrollmentRequiredException ex) {
        incrementSca("enrollment_required");
        return error(HttpStatus.CONFLICT, "SCA_ENROLLMENT_REQUIRED", ex.getMessage());
    }

    @ExceptionHandler(TotpLockedException.class)
    public ResponseEntity<ApiError> handleTotpLocked(TotpLockedException ex) {
        incrementSca("locked");
        return error(HttpStatus.TOO_MANY_REQUESTS, "SCA_LOCKED", ex.getMessage());
    }

    @ExceptionHandler(ScaProviderUnavailableException.class)
    public ResponseEntity<ApiError> handleScaProviderUnavailable(ScaProviderUnavailableException ex) {
        if (metrics != null) {
            metrics.scaEvent("provider_unavailable");
            metrics.providerFailure("sca");
        }
        return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", ex.getMessage());
    }

    /** Core Banking (ou un autre service appelé) injoignable ou en erreur. */
    @ExceptionHandler(RestClientException.class)
    public ResponseEntity<ApiError> handleExternalProviderUnavailable(RestClientException ex) {
        if (metrics != null) {
            metrics.providerFailure("transaction_service");
        }
        return error(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "Un service nécessaire est temporairement indisponible. Réessayez plus tard.");
    }

    @ExceptionHandler(IdempotencyKeyConflictException.class)
    public ResponseEntity<ApiError> handleIdempotencyKeyConflict(IdempotencyKeyConflictException ex) {
        return error(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                "Cette clé d’idempotence a déjà été utilisée pour une autre opération.");
    }

    @ExceptionHandler(DataErasureBlockedException.class)
    public ResponseEntity<ApiError> handleDataErasureBlocked(DataErasureBlockedException ex) {
        return error(HttpStatus.CONFLICT, "DATA_ERASURE_BLOCKED",
                "L’effacement est impossible tant qu’un coffre contient un solde actif.");
    }

    private void incrementSca(String outcome) {
        if (metrics != null) {
            metrics.scaEvent(outcome);
        }
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String code, String message) {
        return ApiError.response(status, code, message);
    }
}
