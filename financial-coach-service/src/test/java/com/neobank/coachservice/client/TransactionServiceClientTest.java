package com.neobank.coachservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.neobank.coachservice.dto.SalaryDetectionDTOs.TransactionFeedItem;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Le Coach appelle Core Banking (étape 8) et lit sa réponse. Le JSON ci-dessous est exactement celui produit par
 * InflowItem de Core Banking (CONTRAT.md §5).
 */
class TransactionServiceClientTest {

    private static final String BASE = "http://core-banking-service:8082";

    @Test
    void appelleCoreBankingAvecLeJwtDeLUtilisateurEtLitLesEntrees() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TransactionServiceClient client = new TransactionServiceClient(builder);
        UUID userId = UUID.fromString("0b2f6a4e-1c1d-4f3e-9d57-8a3c1f2e9b10");
        String since = LocalDate.now().minusDays(90).toString();

        server.expect(requestTo(BASE + "/api/v1/internal/users/" + userId + "/inflows?since=" + since))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer user-jwt"))
                .andRespond(withSuccess("""
                        [{"transactionId":"6f1c2c8e-8a43-4a77-9d1e-0c2b3f4a5b6c","amount":2500.00,
                          "counterpartyName":"FR7610107001011234567890129","label":"Salaire novembre",
                          "executionDate":"2026-11-28","type":"CREDIT"}]""", MediaType.APPLICATION_JSON));

        List<TransactionFeedItem> inflows = client.fetchRecentInflows(userId, "user-jwt");

        server.verify();
        assertThat(inflows).singleElement().satisfies(item -> {
            assertThat(item.amount()).isEqualByComparingTo(new BigDecimal("2500.00"));
            assertThat(item.counterpartyName()).isEqualTo("FR7610107001011234567890129");
            assertThat(item.executionDate()).isEqualTo(LocalDate.parse("2026-11-28"));
            assertThat(item.type()).isEqualTo("CREDIT");
        });
    }
}
