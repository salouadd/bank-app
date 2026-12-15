package com.banking.corebanking.kyc;

/** Le client n'a pas encore fait vérifier son identité (KYC) : pas d'ouverture de compte. Rendu en 409 KYC_REQUIRED. */
public class KycRequiredException extends RuntimeException {
    public KycRequiredException() {
        super("The customer's identity (KYC) must be verified before an account can be opened");
    }
}
