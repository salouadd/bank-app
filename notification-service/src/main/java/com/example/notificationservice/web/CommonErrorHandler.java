package com.example.notificationservice.web;

import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Erreurs techniques communes à tous les services, au format {@link ApiError} (CONTRAT.md §8).
 * Les exceptions métier propres au service sont traitées par son GlobalExceptionHandler, consulté en premier
 * (ordre plus prioritaire) ; tout ce qu'il ne connaît pas arrive ici.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class CommonErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(CommonErrorHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> validation(MethodArgumentNotValidException exception) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError error : exception.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return ResponseEntity.badRequest()
                .body(ApiError.of("VALIDATION_ERROR", "Request contains invalid values", fields));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingRequestHeaderException.class,
            HandlerMethodValidationException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiError> badRequest(Exception exception) {
        String message = switch (exception) {
            case MissingRequestHeaderException missing -> "Missing header: " + missing.getHeaderName();
            case MissingServletRequestParameterException missing -> "Missing parameter: " + missing.getParameterName();
            case IllegalArgumentException illegal when illegal.getMessage() != null -> illegal.getMessage();
            default -> "Request contains invalid or missing values";
        };
        return ApiError.response(HttpStatus.BAD_REQUEST, message);
    }

    /** Refus d'accès levé par la sécurité des méthodes (@PreAuthorize...). */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> forbidden(AccessDeniedException exception) {
        return ApiError.response(HttpStatus.FORBIDDEN, "Access denied");
    }

    /** Exceptions Spring qui portent déjà leur statut HTTP (elles implémentent {@link ErrorResponse}). */
    @ExceptionHandler({ErrorResponseException.class, NoResourceFoundException.class, NoHandlerFoundException.class,
            HttpRequestMethodNotSupportedException.class, HttpMediaTypeNotSupportedException.class,
            HttpMediaTypeNotAcceptableException.class, MaxUploadSizeExceededException.class})
    public ResponseEntity<ApiError> framework(Exception exception) {
        if (!(exception instanceof ErrorResponse error)) {
            return unexpected(exception);
        }
        String detail = error.getBody().getDetail();
        String message = detail != null ? detail : String.valueOf(error.getStatusCode());
        return ApiError.response(error.getStatusCode(), message);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception exception) {
        log.error("Unexpected error", exception);
        return ApiError.response(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected server error occurred");
    }
}
