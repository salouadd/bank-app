package com.digitalbank.payments.web;

import com.digitalbank.payments.corebanking.CoreBankingException.CoreBankingResponse;
import com.digitalbank.payments.security.KycRequiredException;
import org.springframework.http.HttpStatus;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Erreurs propres à Payments : un refus de Core Banking garde son code précis (INSUFFICIENT_FUNDS,
 * ACCOUNT_NOT_ACTIVE...). Le reste passe par {@link CommonErrorHandler}.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PaymentsErrorHandler {

    @ExceptionHandler(CoreBankingResponse.class)
    public ResponseEntity<ApiError> coreBanking(CoreBankingResponse exception) {
        return ApiError.response(exception.getStatusCode(), exception.code(), exception.getReason());
    }

    @ExceptionHandler(KycRequiredException.class)
    public ResponseEntity<ApiError> kycRequired(KycRequiredException exception) {
        return ApiError.response(HttpStatus.FORBIDDEN, "KYC_REQUIRED", exception.getMessage());
    }
}
