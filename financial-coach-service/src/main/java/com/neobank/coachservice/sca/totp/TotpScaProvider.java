package com.neobank.coachservice.sca.totp;

import com.neobank.coachservice.exception.ScaEnrollmentRequiredException;
import com.neobank.coachservice.sca.ScaProvider;

/**
 * Fournisseur SCA par TOTP, hébergé dans le Coach (aucun prestataire externe, aucun envoi de SMS).
 * Rien n'est « envoyé » au moment du défi : le code est déjà affiché dans l'application d'authentification.
 * Le défi est lié à l'intention ; le Coach garantit de son côté l'usage unique de l'intention,
 * son expiration (5 min) et le plafond de 5 essais par intention.
 */
public class TotpScaProvider implements ScaProvider {

    private static final String PREFIX = "totp:";

    private final TotpService totpService;

    public TotpScaProvider(TotpService totpService) {
        this.totpService = totpService;
    }

    @Override
    public String issueChallenge(ChallengeRequest request) {
        if (!totpService.isEnabled(request.userId())) {
            throw new ScaEnrollmentRequiredException();
        }
        return PREFIX + request.intentId();
    }

    @Override
    public boolean verifyChallenge(VerificationRequest request) {
        if (!(PREFIX + request.intentId()).equals(request.challengeId())) {
            return false;
        }
        return totpService.verify(request.userId(), request.code());
    }
}
