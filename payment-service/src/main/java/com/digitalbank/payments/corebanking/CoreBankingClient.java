package com.digitalbank.payments.corebanking;

import com.digitalbank.payments.corebanking.CoreBankingException.Reason;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import com.digitalbank.payments.web.TraceIdFilter;

/**
 * Appels de Payments vers Core Banking (CONTRAT.md §5), sur le réseau interne : http://core-banking-service:8082.
 *
 * <p>Pour un ordre de l'utilisateur, Payments retransmet SON JWT : Core Banking vérifie lui-même que le compte
 * débité lui appartient. Le compte de service (HTTP Basic) ne sert qu'au remboursement d'un virement SEPA rejeté,
 * fait par un job sans utilisateur, et Core Banking le limite au compte technique SEPA sortant.
 */
@Component
public class CoreBankingClient {

    /** Compte tel que renvoyé par Core Banking (GET /api/v1/accounts/by-number/{iban}). */
    public record CoreAccount(UUID id, String accountNumber, UUID customerId, String currency, String status) {}

    /** Virement Core Banking créé (ou rejoué grâce à l'idempotence). */
    public record CoreTransfer(UUID id, String status) {}

    record TransferByNumber(String sourceAccountNumber, String destinationAccountNumber, BigDecimal amount,
                            String description) {}

    private final RestClient rest;
    private final String serviceUsername;
    private final String servicePassword;

    @Autowired
    public CoreBankingClient(@Value("${core-banking.url}") String baseUrl,
                             @Value("${core-banking.connect-timeout}") Duration connectTimeout,
                             @Value("${core-banking.read-timeout}") Duration readTimeout,
                             @Value("${core-banking.service-username}") String serviceUsername,
                             @Value("${core-banking.service-password}") String servicePassword) {
        this(RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory(connectTimeout, readTimeout)),
                serviceUsername, servicePassword);
    }

    /** Pour les tests : un builder déjà lié à un faux serveur. */
    CoreBankingClient(RestClient.Builder builder, String serviceUsername, String servicePassword) {
        this.rest = builder.requestInterceptor(TraceIdFilter.propagate()).build();
        this.serviceUsername = serviceUsername;
        this.servicePassword = servicePassword;
    }

    private static JdkClientHttpRequestFactory requestFactory(Duration connectTimeout, Duration readTimeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    /** Compte par IBAN, vu par l'utilisateur : 404 s'il n'existe pas OU s'il ne lui appartient pas. */
    public CoreAccount findAccount(String accountNumber, String userToken) {
        return call(() -> rest.get()
                .uri("/api/v1/accounts/by-number/{n}", accountNumber)
                .headers(h -> h.setBearerAuth(userToken))
                .retrieve()
                .body(CoreAccount.class));
    }

    /** Virement ordonné par l'utilisateur (depuis son compte). Idempotent sur idempotencyKey. */
    public CoreTransfer transferAsUser(String source, String destination, BigDecimal amount, String description,
                                       String idempotencyKey, String userToken) {
        return transfer(new TransferByNumber(source, destination, amount, description), idempotencyKey,
                h -> h.setBearerAuth(userToken));
    }

    /** Remboursement depuis le compte SEPA sortant, avec le compte de service. Idempotent sur idempotencyKey. */
    public CoreTransfer refundAsService(String sepaOutgoingAccount, String destination, BigDecimal amount,
                                        String description, String idempotencyKey) {
        if (servicePassword == null || servicePassword.isBlank()) {
            throw new CoreBankingException(Reason.CREDENTIALS_REFUSED,
                    "CORE_BANKING_SERVICE_PASSWORD is not set: SEPA refunds are impossible", null);
        }
        return transfer(new TransferByNumber(sepaOutgoingAccount, destination, amount, description), idempotencyKey,
                h -> h.setBasicAuth(serviceUsername, servicePassword));
    }

    private CoreTransfer transfer(TransferByNumber body, String idempotencyKey, Consumer<HttpHeaders> auth) {
        return call(() -> rest.post()
                .uri("/api/v2/transfers/by-account-number")
                .headers(auth)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(CoreTransfer.class));
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpClientErrorException e) {
            throw new CoreBankingException(classify(e), "Core Banking answered " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            // 5xx, délai dépassé, connexion refusée : résultat inconnu
            throw new CoreBankingException(Reason.UNAVAILABLE, "Core Banking unavailable", e);
        }
    }

    /** Traduit une réponse 4xx de Core Banking (voir son GlobalExceptionHandler). */
    static Reason classify(HttpClientErrorException e) {
        String body = e.getResponseBodyAsString();
        return switch (e.getStatusCode().value()) {
            case 404 -> Reason.NOT_FOUND;
            case 401, 403 -> Reason.CREDENTIALS_REFUSED;
            case 400 -> Reason.BAD_REQUEST;
            // Code du format commun (étape 9) ; le texte du message reste lu par compatibilité
            case 409 -> hasCode(body, "INSUFFICIENT_FUNDS") || body.contains("Insufficient funds") ? Reason.INSUFFICIENT_FUNDS
                    : hasCode(body, "ACCOUNT_NOT_ACTIVE") || body.contains("not active") ? Reason.ACCOUNT_NOT_ACTIVE
                    : hasCode(body, "CURRENCY_MISMATCH") || body.contains("different currencies") ? Reason.CURRENCY_MISMATCH
                    : Reason.CONFLICT;
            default -> Reason.CONFLICT;
        };
    }

    /** true si le corps JSON contient {@code "code":"<code>"} (format commun des erreurs, CONTRAT.md §8). */
    static boolean hasCode(String body, String code) {
        return body != null && body.matches("(?s).*\"code\"\\s*:\\s*\"" + code + "\".*");
    }
}
