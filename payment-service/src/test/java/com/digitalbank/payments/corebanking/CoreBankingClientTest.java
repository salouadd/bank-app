package com.digitalbank.payments.corebanking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.digitalbank.payments.corebanking.CoreBankingException.Reason;
import java.math.BigDecimal;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Ce que Payments envoie réellement à Core Banking, et comment il comprend ses réponses. */
class CoreBankingClientTest {

    private static final String BASE = "http://core-banking-service:8082";

    private MockRestServiceServer server;
    private CoreBankingClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CoreBankingClient(builder, "payment-service", "svc-secret");
    }

    @Test
    void rechercheDeCompteRetransmetLeJwtDeLUtilisateur() {
        server.expect(requestTo(BASE + "/api/v1/accounts/by-number/FR7630006000011234567890189"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer user-jwt"))
                .andRespond(withSuccess("""
                        {"id":"6f1c2c8e-8a43-4a77-9d1e-0c2b3f4a5b6c","accountNumber":"FR7630006000011234567890189",
                         "customerId":"0b2f6a4e-1c1d-4f3e-9d57-8a3c1f2e9b10","currency":"EUR","status":"ACTIVE",
                         "balance":12.50,"accountType":"CHECKING"}""", MediaType.APPLICATION_JSON));

        var account = client.findAccount("FR7630006000011234567890189", "user-jwt");

        assertThat(account.currency()).isEqualTo("EUR");
        server.verify();
    }

    @Test
    void virementUtilisateur_cleDIdempotenceEtCorps() {
        server.expect(requestTo(BASE + "/api/v2/transfers/by-account-number"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer user-jwt"))
                .andExpect(header("Idempotency-Key", "payment-42"))
                .andExpect(content().json("""
                        {"sourceAccountNumber":"FR76A","destinationAccountNumber":"FR76B","amount":10.00,
                         "description":"loyer"}"""))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"id\":\"6f1c2c8e-8a43-4a77-9d1e-0c2b3f4a5b6c\",\"status\":\"COMPLETED\"}"));

        var done = client.transferAsUser("FR76A", "FR76B", new BigDecimal("10.00"), "loyer", "payment-42", "user-jwt");

        assertThat(done.status()).isEqualTo("COMPLETED");
        server.verify();
    }

    @Test
    void remboursementAvecLeCompteDeService() {
        String basic = "Basic " + Base64.getEncoder().encodeToString("payment-service:svc-secret".getBytes());
        server.expect(requestTo(BASE + "/api/v2/transfers/by-account-number"))
                .andExpect(header("Authorization", basic))
                .andExpect(header("Idempotency-Key", "refund-7"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"id\":\"6f1c2c8e-8a43-4a77-9d1e-0c2b3f4a5b6c\",\"status\":\"COMPLETED\"}"));

        client.refundAsService("NEOBANK-SEPA-OUT", "FR76A", BigDecimal.TEN, "refund", "refund-7");
        server.verify();
    }

    @Test
    void fondsInsuffisants_refusDefinitif409() {
        server.expect(requestTo(BASE + "/api/v2/transfers/by-account-number"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"status\":409,\"message\":\"Insufficient funds in source account: x\"}"));

        assertThatThrownBy(() -> client.transferAsUser("A", "B", BigDecimal.ONE, "d", "k", "t"))
                .isInstanceOfSatisfying(CoreBankingException.class, e -> {
                    assertThat(e.reason()).isEqualTo(Reason.INSUFFICIENT_FUNDS);
                    assertThat(e.outcomeUnknown()).isFalse();
                    assertThat(e.toResponse().getStatusCode().value()).isEqualTo(409);
                });
    }

    @Test
    void refusLuDepuisLeCodeDuFormatCommun() {
        server.expect(requestTo(BASE + "/api/v2/transfers/by-account-number"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"ACCOUNT_NOT_ACTIVE\",\"message\":\"Blocked\",\"traceId\":\"t-12345678\"}"));

        assertThatThrownBy(() -> client.transferAsUser("A", "B", BigDecimal.ONE, "d", "k", "t"))
                .isInstanceOfSatisfying(CoreBankingException.class,
                        e -> assertThat(e.reason()).isEqualTo(Reason.ACCOUNT_NOT_ACTIVE));
    }

    @Test
    void leTraceIdDeLaRequeteEstTransmisACoreBanking() {
        server.expect(requestTo(BASE + "/api/v1/accounts/by-number/FR76A"))
                .andExpect(header("X-Trace-Id", "trace-from-gateway-0001"))
                .andRespond(withSuccess("""
                        {"id":"6f1c2c8e-8a43-4a77-9d1e-0c2b3f4a5b6c","accountNumber":"FR76A",
                         "customerId":"0b2f6a4e-1c1d-4f3e-9d57-8a3c1f2e9b10","currency":"EUR","status":"ACTIVE",
                         "balance":1,"accountType":"CHECKING"}""", MediaType.APPLICATION_JSON));

        org.slf4j.MDC.put("traceId", "trace-from-gateway-0001");
        try {
            client.findAccount("FR76A", "user-jwt");
        } finally {
            org.slf4j.MDC.remove("traceId");
        }
        server.verify();
    }

    @Test
    void erreurServeur_resultatInconnu503() {
        server.expect(requestTo(BASE + "/api/v2/transfers/by-account-number")).andRespond(withServerError());

        assertThatThrownBy(() -> client.transferAsUser("A", "B", BigDecimal.ONE, "d", "k", "t"))
                .isInstanceOfSatisfying(CoreBankingException.class, e -> {
                    assertThat(e.outcomeUnknown()).isTrue();
                    assertThat(e.toResponse().getStatusCode().value()).isEqualTo(503);
                });
    }

    @Test
    void sansMotDePasseDeServiceLeRemboursementEstImpossible() {
        CoreBankingClient sansSecret = new CoreBankingClient(RestClient.builder().baseUrl(BASE), "payment-service", "");
        assertThatThrownBy(() -> sansSecret.refundAsService("S", "D", BigDecimal.ONE, "d", "k"))
                .isInstanceOf(CoreBankingException.class);
    }
}
