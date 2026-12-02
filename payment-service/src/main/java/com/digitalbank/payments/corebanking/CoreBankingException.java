package com.digitalbank.payments.corebanking;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Échec d'un appel à Core Banking.
 *
 * <ul>
 *   <li>{@link Reason#UNAVAILABLE} : Core Banking injoignable, en erreur 5xx ou trop lent. On ne sait PAS si
 *       l'argent a bougé : l'ordre reste en attente et se reprend avec la même clé d'idempotence.</li>
 *   <li>toutes les autres raisons : refus définitif, rien n'a bougé.</li>
 * </ul>
 */
public class CoreBankingException extends RuntimeException {

    public enum Reason {
        NOT_FOUND, INSUFFICIENT_FUNDS, ACCOUNT_NOT_ACTIVE, CURRENCY_MISMATCH, CONFLICT, BAD_REQUEST, CREDENTIALS_REFUSED,
        UNAVAILABLE
    }

    private final Reason reason;

    public CoreBankingException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    /** true si l'on ne sait pas si l'argent a bougé (il faut réessayer avec la même clé, jamais annuler). */
    public boolean outcomeUnknown() {
        return reason == Reason.UNAVAILABLE;
    }

    /**
     * Réponse renvoyée au client de Payments. Messages volontairement génériques : aucun identifiant de compte
     * Core Banking ne doit fuiter. CONTRAT.md §8 : fonds insuffisants = 409.
     */
    public CoreBankingResponse toResponse() {
        return switch (reason) {
            case NOT_FOUND -> new CoreBankingResponse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Account not found");
            case INSUFFICIENT_FUNDS -> new CoreBankingResponse(HttpStatus.CONFLICT, "INSUFFICIENT_FUNDS", "Insufficient funds");
            case ACCOUNT_NOT_ACTIVE -> new CoreBankingResponse(HttpStatus.CONFLICT, "ACCOUNT_NOT_ACTIVE", "Account is not active");
            case CURRENCY_MISMATCH -> new CoreBankingResponse(HttpStatus.BAD_REQUEST, "CURRENCY_MISMATCH", "Currency mismatch");
            case CONFLICT -> new CoreBankingResponse(HttpStatus.CONFLICT, "CONFLICT", "Transfer refused by Core Banking");
            case BAD_REQUEST -> new CoreBankingResponse(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Invalid transfer request");
            case CREDENTIALS_REFUSED -> new CoreBankingResponse(HttpStatus.BAD_GATEWAY, "BAD_GATEWAY",
                    "Core Banking refused the credentials");
            case UNAVAILABLE -> new CoreBankingResponse(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "Core Banking unavailable: retry with the same Idempotency-Key");
        };
    }

    /** Réponse HTTP au client, avec le code précis du contrat (§8), ex. INSUFFICIENT_FUNDS. */
    public static class CoreBankingResponse extends ResponseStatusException {

        private final String code;

        CoreBankingResponse(HttpStatus status, String code, String message) {
            super(status, message);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
