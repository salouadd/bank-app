package com.neobank.gateway.config;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.GatewayFilterSpec;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.gateway.route.builder.UriSpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import java.time.Duration;

/**
 * Table de routage du gateway.
 * Identity, Payments et Notification : retrait du préfixe "/api". Core Banking v1 : "/api/accounts" réécrit
 * en "/api/v1/accounts". Core Banking v2 et Financial Coach : chemin transmis sans modification (CONTRAT.md §4).
 * Les adresses viennent de GatewayProperties (variables d'environnement), jamais écrites en dur ici.
 */
@Configuration
public class RoutesConfig {

    @Bean
    public RouteLocator routes(RouteLocatorBuilder builder, GatewayProperties properties) {
        GatewayProperties.Services services = properties.services();

        // Table alignée sur CONTRAT.md §4 : un seul préfixe public "/api/..." par service.
        return builder.routes()
                // Identity & KYC : inscription, connexion, profil, KYC. "/api/users/login" -> "/users/login"
                .route("identity", r -> r
                        .path("/api/users/**", "/api/kyc/**")
                        .filters(f -> standardFilters(f, "identity"))   // retire "/api" + dédoublonne CORS
                        .uri(services.identity().toString()))
                .route("identity-jwks", r -> r
                        .path("/.well-known/jwks.json")
                        .filters(f -> standardFilters(f, "identity", false))
                        .uri(services.identity().toString()))
                // Analyse IA du Coach : même service, mais son propre circuit avec un délai long (le modèle de langage
                // met plusieurs secondes à répondre). Ordre -1 : cette route passe avant la route générique du Coach.
                .route(ResilienceConfig.AI_CIRCUIT, r -> r
                        .order(-1)
                        .path("/api/v1/coach/analyze-budget")
                        .filters(f -> standardFilters(f, ResilienceConfig.AI_CIRCUIT, false))
                        .uri(services.financialCoach().toString()))
                // Financial Coach valide aussi le JWT avec le JWKS public d'Identity.
                .route("financial-coach", r -> r
                        .path("/api/v1/coach/**")
                        .filters(f -> standardFilters(f, "financial-coach", false))
                        .uri(services.financialCoach().toString()))
                // Core Banking v1 : comptes et soldes. Core Banking sert "/api/v1/accounts/**" :
                // "/api/accounts/42/balance" -> "/api/v1/accounts/42/balance"
                .route("banking", r -> r
                        .path("/api/accounts", "/api/accounts/**")
                        .filters(f -> standardFilters(
                                f.rewritePath("^/api/accounts(?<rest>/.*)?$", "/api/v1/accounts${rest}"),
                                "banking", false))
                        .uri(services.banking().toString()))
                // Core Banking v2 en lecture (historique paginé, ledger) : chemin transmis tel quel.
                // "/api/v2/transfers" n'est PAS routé : les clients déplacent l'argent via Payments uniquement.
                .route("banking-v2", r -> r
                        .path("/api/v2/accounts/**", "/api/v2/transactions", "/api/v2/transactions/**",
                                "/api/v2/ledger/**")
                        .filters(f -> standardFilters(f, "banking", false))
                        .uri(services.banking().toString()))
                // Payment : virements (l'en-tête Idempotency-Key est transmis sans modification)
                .route("payment", r -> r
                        .path("/api/payments/**")
                        .filters(f -> standardFilters(f, "payment"))
                        .uri(services.payment().toString()))
                // Notification : historique des notifications d'un utilisateur
                .route("notification", r -> r
                        .path("/api/notifications/**")
                        .filters(f -> standardFilters(f, "notification"))
                        .uri(services.notification().toString()))
                // Release : APK de l'app mobile (CONTRAT.md §4.8). "/api/releases/latest" -> "/releases/latest".
                // Son propre circuit, avec un délai long : le délai couvre le transfert complet de l'APK.
                .route(ResilienceConfig.RELEASE_CIRCUIT, r -> r
                        .path("/api/releases", "/api/releases/**")
                        .filters(f -> standardFilters(f, ResilienceConfig.RELEASE_CIRCUIT))
                        .uri(services.release().toString()))
                .build();
    }

    /**
     * Filtres communs aux routes : retrait optionnel du préfixe "/api", suppression des doublons
     * d'en-têtes CORS et X-Trace-Id, puis circuit breaker et retry des seules lectures.
     * Le gateway ajoute déjà ses propres en-têtes CORS ; si un service en ajoute aussi, le navigateur
     * rejette la réponse ("multiple values"). Même chose pour X-Trace-Id si un service le renvoie : le client doit
     * en recevoir un seul. On garde la première valeur, celle du gateway.
     */
    private static UriSpec standardFilters(GatewayFilterSpec f, String service) {
        return standardFilters(f, service, true);
    }

    private static UriSpec standardFilters(GatewayFilterSpec f, String service, boolean stripApiPrefix) {
        GatewayFilterSpec filters = stripApiPrefix ? f.stripPrefix(1) : f;
        return filters
                .dedupeResponseHeader("Access-Control-Allow-Origin Access-Control-Allow-Credentials X-Trace-Id", "RETAIN_FIRST")
                // B7 : un circuit breaker par service (le nom = l'identifiant du circuit). Sont comptés comme échecs :
                // service injoignable, délai dépassé (voir ResilienceConfig) et réponses 502/503/504 du service.
                // Les 4xx et les 500 métier (ex. 409 INSUFFICIENT_FUNDS) ne sont jamais touchés : le client les reçoit tels quels.
                .circuitBreaker(config -> config
                        .setName(service)
                        .setFallbackUri("forward:/fallback/" + service)
                        .addStatusCode("502")
                        .addStatusCode("503")
                        .addStatusCode("504"))
                // B15 : retry limité aux lectures (GET), cahier des charges §7 : 2 tentatives de plus au maximum, avec attente
                // croissante (50 ms puis 100 ms). Jamais sur POST/PUT/PATCH/DELETE : rejouer un virement risquerait de le doubler.
                // Placé APRÈS le circuit breaker (donc à l'intérieur) : le délai de 3 s couvre toutes les tentatives, et seul
                // l'échec final compte pour l'ouverture du circuit.
                .retry(retry -> retry
                        .setRetries(2)
                        .setMethods(HttpMethod.GET)
                        .setStatuses(HttpStatus.BAD_GATEWAY, HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.GATEWAY_TIMEOUT)
                        .setBackoff(Duration.ofMillis(50), Duration.ofMillis(500), 2, true));
    }
}
