package com.banking.corebanking.kyc;

/** Identity ne répond pas : on ne peut pas vérifier le KYC, donc on refuse (503), on n'ouvre jamais « au cas où ». */
public class IdentityUnavailableException extends RuntimeException {
    public IdentityUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
