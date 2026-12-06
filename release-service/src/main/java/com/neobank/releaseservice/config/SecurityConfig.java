package com.neobank.releaseservice.config;

import com.neobank.releaseservice.web.SecurityErrors;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Sécurité de release-service (CONTRAT.md §2 et §4.8) : JWT d'Identity uniquement, aucun compte local.
 *
 * <ul>
 *   <li>ADMIN : envoyer, lister, publier, révoquer.</li>
 *   <li>USER et ADMIN : dernière version, téléchargement (un USER ne télécharge qu'une version publiée).</li>
 *   <li>Public : {@code GET /releases/check-update}, pour que l'app mobile sache avant connexion qu'une mise à jour
 *       (éventuellement obligatoire) existe. Ne renvoie que les métadonnées d'une version publiée.</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Set<String> VALID_ROLES = Set.of("USER", "ADMIN", "ROLE_USER", "ROLE_ADMIN");

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(SecurityErrors.unauthorized())
                        .accessDeniedHandler(SecurityErrors.forbidden()))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(SecurityErrors.unauthorized())
                        .accessDeniedHandler(SecurityErrors.forbidden())
                        .jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").hasRole("ADMIN")

                        .requestMatchers(HttpMethod.GET, "/releases/check-update").permitAll()
                        .requestMatchers(HttpMethod.GET, "/releases/latest", "/releases/*/download")
                                .hasAnyRole("USER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/releases").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/releases").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/releases/*/publish", "/releases/*/revoke").hasRole("ADMIN")

                        .anyRequest().denyAll());
        return http.build();
    }

    /** RS256 avec la clé publique d'Identity (JWKS), puis expiration, émetteur et audience. */
    @Bean
    public JwtDecoder jwtDecoder(@Value("${security.jwt.jwks-uri}") String jwksUri,
                                 @Value("${security.jwt.issuer}") String issuer,
                                 @Value("${security.jwt.audience}") String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwksUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(jwtValidator(issuer, audience));
        return decoder;
    }

    public static OAuth2TokenValidator<Jwt> jwtValidator(String issuer, String audience) {
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> {
            List<String> audiences = jwt.getAudience();
            return audiences != null && audiences.contains(audience)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(
                            new OAuth2Error("invalid_token", "Required audience is missing", null));
        };
        return new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer), audienceValidator);
    }

    /** Claim "role" → autorité Spring ; toute valeur inconnue ne donne aucun droit. */
    public static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String role = jwt.getClaimAsString("role");
            if (role == null || !VALID_ROLES.contains(role)) {
                return List.<GrantedAuthority>of();
            }
            return List.<GrantedAuthority>of(new SimpleGrantedAuthority(role.startsWith("ROLE_") ? role : "ROLE_" + role));
        });
        return converter;
    }
}
