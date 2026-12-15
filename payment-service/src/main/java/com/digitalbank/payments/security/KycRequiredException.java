package com.digitalbank.payments.security;

/**
 * Opération refusée : l'identité du client n'est pas encore vérifiée (KYC). Rendue en 403 KYC_REQUIRED.
 */
public class KycRequiredException extends RuntimeException {
    public KycRequiredException() {
        super("Votre identité doit être vérifiée (KYC) avant de faire des virements ou d'ajouter des bénéficiaires. Si elle vient d'être validée, reconnectez-vous.");
    }
}
