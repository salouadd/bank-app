package com.neobank.releaseservice.exception;

import com.neobank.releaseservice.web.ApiError;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Erreurs métier de release-service (CONTRAT.md §8) ; le reste passe par CommonErrorHandler. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidApkException.class)
    public ResponseEntity<ApiError> invalidApk(InvalidApkException exception) {
        return ApiError.response(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_APK", exception.getMessage());
    }

    @ExceptionHandler(ReleaseNotFoundException.class)
    public ResponseEntity<ApiError> notFound(ReleaseNotFoundException exception) {
        return ApiError.response(HttpStatus.NOT_FOUND, "NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(ReleaseConflictException.class)
    public ResponseEntity<ApiError> conflict(ReleaseConflictException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "CONFLICT", exception.getMessage());
    }

    /** Ex. deux envois simultanés du même versionCode (contrainte unique). Jamais de détail SQL. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> dataIntegrity(DataIntegrityViolationException exception) {
        return ApiError.response(HttpStatus.CONFLICT, "CONFLICT", "The request conflicts with existing data");
    }
}
