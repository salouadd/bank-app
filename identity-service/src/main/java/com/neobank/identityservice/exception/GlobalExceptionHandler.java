package com.neobank.identityservice.exception;

import com.neobank.identityservice.web.ApiError;
import com.neobank.identityservice.web.CommonErrorHandler;
import jakarta.validation.ConstraintViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Erreurs métier d'Identity, au format commun {@code {code, message, traceId}} (CONTRAT.md §8).
 * Les erreurs techniques (validation des DTO, corps illisible, 404 de route, 500...) sont traitées par
 * {@link CommonErrorHandler}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> constraintViolation(ConstraintViolationException ex) {
        return ApiError.response(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Les paramètres fournis sont invalides");
    }

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ApiError> invalidRequest(InvalidRequestException ex) {
        return ApiError.response(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> uploadTooLarge(MaxUploadSizeExceededException ex) {
        return ApiError.response(HttpStatus.PAYLOAD_TOO_LARGE, "Le fichier dépasse la taille maximale autorisée");
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ApiError> emailAlreadyExists(EmailAlreadyExistsException ex) {
        return ApiError.response(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", ex.getMessage());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> notFound(ResourceNotFoundException ex) {
        return ApiError.response(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(InvalidKycTransitionException.class)
    public ResponseEntity<ApiError> invalidKycTransition(InvalidKycTransitionException ex) {
        return ApiError.response(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiError> invalidCredentials(InvalidCredentialsException ex) {
        return ApiError.response(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }
}
