package com.banking.corebanking.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Deux façons de s'authentifier (CONTRAT.md §2 et §4.2) :
 * <ul>
 *   <li><b>bearerAuth</b> : le JWT RS256 émis par Identity (clients, via le gateway, et le Coach) ;</li>
 *   <li><b>basicAuth</b> : comptes techniques ADMIN, OPERATOR et PAYMENT_SERVICE, sur le réseau interne.</li>
 * </ul>
 * Les deux exigences sont alternatives : l'une ou l'autre suffit.
 */
@Configuration
@OpenAPIDefinition(
        info = @Info(
                title = "Core Banking Service API",
                version = "v2",
                description = "API bancaire : comptes, dépôts, retraits, virements, historique et grand livre. "
                        + "Authentification par JWT d'Identity (Bearer), ou HTTP Basic pour les comptes techniques "
                        + "(ADMIN, OPERATOR, PAYMENT_SERVICE)."
        ),
        security = {
                @SecurityRequirement(name = "bearerAuth"),
                @SecurityRequirement(name = "basicAuth")
        }
)
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
@SecurityScheme(
        name = "basicAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "basic"
)
public class OpenApiConfig {
}
