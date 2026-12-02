package com.neobank.coachservice.client;

import com.neobank.coachservice.dto.SalaryDetectionDTOs.TransactionFeedItem;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import com.neobank.coachservice.web.TraceIdFilter;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Client de Core Banking : GET /api/v1/internal/users/{userId}/inflows (bloqué au gateway, appel interne). */
@Component
public class TransactionServiceClient {

    private final RestClient restClient;

    /** Pour les tests : builder déjà lié à un faux serveur. */
    TransactionServiceClient(RestClient.Builder builder) {
        this.restClient = builder.requestInterceptor(TraceIdFilter.propagate()).build();
    }

    @Autowired
    public TransactionServiceClient(@Value("${services.transaction-service.base-url}") String baseUrl) {
        this(RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory())
                .defaultHeader(HttpHeaders.USER_AGENT, "financial-coach-service"));
    }

    /** Délais courts : Core Banking indisponible donne vite une erreur (503) au lieu de bloquer la requête. */
    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return factory;
    }

    /**
     * Entrées d'argent des 90 derniers jours, fournies par Core Banking (CONTRAT.md §5, étape 8).
     * Le JWT transmis est celui de l'utilisateur : Core Banking vérifie que userId est bien le sien.
     */
    public List<TransactionFeedItem> fetchRecentInflows(UUID userId, String internalServiceJwt) {
        return restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/internal/users/{userId}/inflows")
                        .queryParam("since", LocalDate.now().minusDays(90).toString())
                        .build(userId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + internalServiceJwt)
                .retrieve()
                .body(new ParameterizedTypeReference<List<TransactionFeedItem>>() {});
    }
}
