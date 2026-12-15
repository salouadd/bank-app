package com.banking.corebanking.exception;

import com.banking.corebanking.web.ApiError;
import com.banking.corebanking.web.CommonErrorHandler;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Erreurs métier de Core Banking, au format commun {@code {code, message, traceId}} (CONTRAT.md §8).
 * Les erreurs techniques (validation, corps illisible, 404 de route, 500...) sont traitées par
 * {@link CommonErrorHandler}.
 *
 * <p>Les messages restent stables : Payments lit le {@code code} et, par compatibilité, le message
 * ({@code CoreBankingClient.classify}).
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> notFound(ResourceNotFoundException exception) {
        return ApiError.response(HttpStatus.NOT_FOUND, "NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(InsufficientFundsException.class)
    public ResponseEntity<ApiError> insufficientFunds(InsufficientFundsException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "INSUFFICIENT_FUNDS", exception.getMessage());
    }

    @ExceptionHandler(AccountNotActiveException.class)
    public ResponseEntity<ApiError> accountNotActive(AccountNotActiveException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "ACCOUNT_NOT_ACTIVE", exception.getMessage());
    }

    @ExceptionHandler(CurrencyMismatchException.class)
    public ResponseEntity<ApiError> currencyMismatch(CurrencyMismatchException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "CURRENCY_MISMATCH", exception.getMessage());
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiError> idempotencyConflict(IdempotencyConflictException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(InvalidAccountStatusTransitionException.class)
    public ResponseEntity<ApiError> invalidTransition(InvalidAccountStatusTransitionException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "CONFLICT", exception.getMessage());
    }

    /** Contrainte de base violée (doublon...) : on ne renvoie jamais le détail SQL. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> dataIntegrity(DataIntegrityViolationException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with existing data");
    }

    @ExceptionHandler(com.banking.corebanking.kyc.KycRequiredException.class)
    public ResponseEntity<ApiError> kycRequired(com.banking.corebanking.kyc.KycRequiredException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "KYC_REQUIRED", exception.getMessage());
    }

    @ExceptionHandler(com.banking.corebanking.kyc.IdentityUnavailableException.class)
    public ResponseEntity<ApiError> identityUnavailable(com.banking.corebanking.kyc.IdentityUnavailableException exception) {
        return ApiError.response(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "KYC cannot be checked right now, retry later");
    }
}
