package com.neobank.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Réglages de résilience (préfixe "gateway.resilience", B7), tous modifiables par variable d'environnement.
 * Volontairement séparés de GatewayProperties pour ne pas toucher aux tests des blocs précédents.
 *
 * @param timeoutMs         délai maximal d'un appel aval, en millisecondes (contrat §7 : 2 à 3 s)
 * @param windowSize        nombre d'appels récents sur lesquels le circuit calcule son taux d'échec
 * @param minimumCalls      nombre d'appels minimum avant toute décision (évite d'ouvrir sur 1 seul échec)
 * @param failureRatePercent pourcentage d'échecs qui ouvre le circuit
 * @param openSeconds       durée d'ouverture : pendant ce temps, réponse 503 immédiate sans appeler le service
 * @param halfOpenCalls     appels d'essai autorisés ensuite ; s'ils réussissent, le circuit se referme
 * @param aiTimeoutMs       délai propre à l'analyse IA du Coach (/api/v1/coach/analyze-budget), qui attend la réponse
 *                          d'un modèle de langage : plusieurs secondes sont normales. 0 ou absent = 30 000 ms
 * @param releaseTimeoutMs  délai des routes de release-service ({@code /api/releases/**}) : le délai couvre tout
 *                          l'échange, corps compris, et un APK de 150 Mo sur une connexion mobile prend plusieurs
 *                          minutes. 0 ou absent = 600 000 ms (10 min)
 */
@ConfigurationProperties(prefix = "gateway.resilience")
public record ResilienceProperties(int timeoutMs, int windowSize, int minimumCalls,
                                   int failureRatePercent, int openSeconds, int halfOpenCalls,
                                   int aiTimeoutMs, int releaseTimeoutMs) {

    /** Délai de l'analyse IA : 30 s si non renseigné. */
    public int effectiveAiTimeoutMs() {
        return aiTimeoutMs > 0 ? aiTimeoutMs : 30_000;
    }

    /** Délai des transferts d'APK : 10 min si non renseigné. */
    public int effectiveReleaseTimeoutMs() {
        return releaseTimeoutMs > 0 ? releaseTimeoutMs : 600_000;
    }
}
