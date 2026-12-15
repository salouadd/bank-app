package com.banking.corebanking.kyc;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.banking.corebanking.exception.ResourceNotFoundException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class CustomerKycGuardTest {

    private static final UUID CUSTOMER = UUID.randomUUID();
    private static final String URL = "http://identity/users/admin/" + CUSTOMER;

    private MockRestServiceServer identity;
    private CustomerKycGuard guard;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://identity");
        identity = MockRestServiceServer.bindTo(builder).build();
        guard = new CustomerKycGuard(builder.build());
        Jwt jwt = Jwt.withTokenValue("admin-jwt").header("alg", "RS256").claim("role", "ROLE_ADMIN")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static String user(String status) {
        return "{\"id\":\"" + CUSTOMER + "\",\"email\":\"c@example.invalid\",\"role\":\"ROLE_USER\",\"status\":\"" + status + "\"}";
    }

    @Test
    void kycValide_autorise_etLeJwtDeLAdminEstTransmis() {
        identity.expect(requestTo(URL)).andExpect(header("Authorization", "Bearer admin-jwt"))
                .andRespond(withSuccess(user("ACTIVE"), MediaType.APPLICATION_JSON));
        assertThatCode(() -> guard.requireVerified(CUSTOMER)).doesNotThrowAnyException();
        identity.verify();
    }

    @Test
    void kycEnAttente_refuse() {
        identity.expect(requestTo(URL)).andRespond(withSuccess(user("PENDING_KYC"), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> guard.requireVerified(CUSTOMER)).isInstanceOf(KycRequiredException.class);
    }

    @Test
    void clientSuspendu_refuse() {
        identity.expect(requestTo(URL)).andRespond(withSuccess(user("SUSPENDED"), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> guard.requireVerified(CUSTOMER)).isInstanceOf(KycRequiredException.class);
    }

    @Test
    void clientInconnu_404() {
        identity.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> guard.requireVerified(CUSTOMER)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void identityEnPanne_refuseEn503_jamaisDOuvertureParDefaut() {
        identity.expect(requestTo(URL)).andRespond(withServerError());
        assertThatThrownBy(() -> guard.requireVerified(CUSTOMER)).isInstanceOf(IdentityUnavailableException.class);
    }

    @Test
    void sansJwt_compteBasicDeBackOffice_refuse() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", null, AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
        assertThatThrownBy(() -> guard.requireVerified(CUSTOMER)).isInstanceOf(AccessDeniedException.class);
    }
}
