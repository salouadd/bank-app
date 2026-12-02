package com.banking.corebanking.config;

import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import com.banking.corebanking.web.SecurityErrors;

/**
 * Sécurité de Core Banking (CONTRAT.md §2 et §4.2).
 *
 * <h2>Deux façons de s'authentifier</h2>
 * <ul>
 *   <li><b>JWT Bearer</b> émis par identity-service (clients via le gateway, et appels de service à service qui
 *       retransmettent le JWT de l'utilisateur, ex. Payments). Rôles : {@code ROLE_USER}, {@code ROLE_ADMIN}.</li>
 *   <li><b>HTTP Basic</b> pour les comptes internes de back-office : {@code ADMIN} et {@code OPERATOR}
 *       (variables {@code BANKING_ADMIN_*}, {@code BANKING_OPERATOR_*}). Jamais exposé par le gateway, qui exige un JWT.</li>
 * </ul>
 *
 * <h2>Droits</h2>
 * Les règles d'URL ci-dessous décident QUI peut appeler une route. Pour un {@code ROLE_USER}, le contrôle de
 * propriété (« ce compte est-il le sien ? ») est fait dans les contrôleurs par {@link com.banking.corebanking.security.AccessGuard}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Valeurs du claim "role" reconnues (Identity émet ROLE_USER / ROLE_ADMIN). Toute autre valeur ne donne aucun droit. */
    private static final Set<String> VALID_ROLES = Set.of("USER", "ADMIN", "ROLE_USER", "ROLE_ADMIN");

    private static final String[] PRIVILEGED = {"ADMIN", "OPERATOR"};

    @Value("${BANKING_ADMIN_USERNAME:admin}")
    private String adminUsername;

    @Value("${BANKING_ADMIN_PASSWORD}")
    private String adminPassword;

    @Value("${BANKING_OPERATOR_USERNAME:operator}")
    private String operatorUsername;

    @Value("${BANKING_OPERATOR_PASSWORD}")
    private String operatorPassword;

    /** Compte de service de Payments (remboursements SEPA). Sans mot de passe, le compte n'existe pas. */
    @Value("${PAYMENT_SERVICE_USERNAME:payment-service}")
    private String paymentServiceUsername;

    @Value("${PAYMENT_SERVICE_PASSWORD:}")
    private String paymentServicePassword;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(PasswordEncoder encoder) {
        UserDetails admin = User.builder()
                .username(adminUsername)
                .password(encoder.encode(adminPassword))
                .roles("ADMIN")
                .build();

        UserDetails operator = User.builder()
                .username(operatorUsername)
                .password(encoder.encode(operatorPassword))
                .roles("OPERATOR")
                .build();

        InMemoryUserDetailsManager users = new InMemoryUserDetailsManager(admin, operator);
        if (paymentServicePassword != null && !paymentServicePassword.isBlank()) {
            users.createUser(User.builder()
                    .username(paymentServiceUsername)
                    .password(encoder.encode(paymentServicePassword))
                    .roles("PAYMENT_SERVICE")
                    .build());
        }
        return users;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(basic -> basic.authenticationEntryPoint(SecurityErrors.unauthorized()))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(SecurityErrors.unauthorized())
                        .accessDeniedHandler(SecurityErrors.forbidden()))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(SecurityErrors.unauthorized())
                        .accessDeniedHandler(SecurityErrors.forbidden())
                        .jwt(jwt -> jwt
                        .decoder(jwtDecoder)
                        .jwtAuthenticationConverter(jwtAuthenticationConverter())))
                .authorizeHttpRequests(auth -> auth
                        // Sondes de santé (Docker / Kubernetes) : aucune donnée sensible
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus").permitAll()

                        // Swagger / OpenAPI — accessible à tous les utilisateurs authentifiés
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").authenticated()

                        // Modification de statut — ADMIN uniquement
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/accounts/*/status").hasRole("ADMIN")

                        // Back-office : liste de tous les comptes, création, dépôt, retrait, toutes les transactions
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounts").hasAnyRole(PRIVILEGED)
                        .requestMatchers(HttpMethod.POST, "/api/v1/accounts").hasAnyRole(PRIVILEGED)
                        .requestMatchers(HttpMethod.POST, "/api/v1/accounts/*/deposit", "/api/v1/accounts/*/withdraw")
                                .hasAnyRole(PRIVILEGED)
                        .requestMatchers(HttpMethod.GET, "/api/v1/transactions").hasAnyRole(PRIVILEGED)

                        // Virement par IBAN : Payments (JWT de l'utilisateur, ou son compte de service pour un
                        // remboursement SEPA ; TransferController limite ce compte au compte SEPA sortant)
                        .requestMatchers(HttpMethod.POST, "/api/v2/transfers/by-account-number")
                                .hasAnyRole("USER", "ADMIN", "OPERATOR", "PAYMENT_SERVICE")

                        // Toutes les autres routes API : clients (avec contrôle de propriété) et back-office
                        .requestMatchers("/api/**").hasAnyRole("USER", "ADMIN", "OPERATOR")

                        // Tout le reste est refusé
                        .anyRequest().denyAll()
                );

        return http.build();
    }

    /**
     * Décodeur JWT : signature RS256 vérifiée avec la clé publique d'Identity (JWKS), puis expiration, émetteur
     * et audience. La clé est téléchargée au premier token reçu, pas au démarrage : le service démarre même si
     * Identity n'est pas encore prêt.
     */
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

    /** Convertit le claim "role" (ROLE_USER, ROLE_ADMIN, ou sans préfixe) en autorité Spring. */
    public static JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String authority = authorityForRole(jwt.getClaimAsString("role"));
            return authority == null
                    ? List.<GrantedAuthority>of()
                    : List.<GrantedAuthority>of(new SimpleGrantedAuthority(authority));
        });
        return converter;
    }

    public static String authorityForRole(String role) {
        if (role == null || !VALID_ROLES.contains(role)) {
            return null;
        }
        return role.startsWith("ROLE_") ? role : "ROLE_" + role;
    }
}
