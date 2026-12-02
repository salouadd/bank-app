package com.banking.corebanking.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.banking.corebanking.config.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

/** Règles de validité d'un JWT et conversion du rôle (CONTRAT.md §2). */
class JwtRulesTest {

    private final OAuth2TokenValidator<Jwt> validator = SecurityConfig.jwtValidator("identity-service", "neobank-api");

    private static Jwt token(String issuer, List<String> audience, Instant expiresAt) {
        return Jwt.withTokenValue("t").header("alg", "RS256")
                .issuer(issuer).audience(audience)
                .issuedAt(expiresAt.minusSeconds(900)).expiresAt(expiresAt)
                .claim("userId", "0b2f6a4e-1c1d-4f3e-9d57-8a3c1f2e9b10").claim("role", "ROLE_USER")
                .build();
    }

    @Test
    void tokenDIdentityValideEstAccepte() {
        assertThat(validator.validate(token("identity-service", List.of("neobank-api"), Instant.now().plusSeconds(60)))
                .hasErrors()).isFalse();
    }

    @Test
    void mauvaisEmetteurMauvaiseAudienceOuExpireSontRefuses() {
        Instant later = Instant.now().plusSeconds(60);
        assertThat(validator.validate(token("autre", List.of("neobank-api"), later)).hasErrors()).isTrue();
        assertThat(validator.validate(token("identity-service", List.of("financial-coach-service"), later)).hasErrors())
                .isTrue();
        assertThat(validator.validate(token("identity-service", List.of("neobank-api"), Instant.now().minusSeconds(120)))
                .hasErrors()).isTrue();
    }

    @Test
    void roleConverti() {
        assertThat(SecurityConfig.authorityForRole("ROLE_USER")).isEqualTo("ROLE_USER");
        assertThat(SecurityConfig.authorityForRole("ADMIN")).isEqualTo("ROLE_ADMIN");
        assertThat(SecurityConfig.authorityForRole("OPERATOR")).isNull();   // OPERATOR n'existe qu'en HTTP Basic
        assertThat(SecurityConfig.authorityForRole(null)).isNull();
    }
}
