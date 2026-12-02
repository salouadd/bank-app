package com.neobank.identityservice.messaging;


import tools.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envoie {@code user.registered} à Notification (CONTRAT.md §6) : clé = userId, valeur = JSON
 * {@code {"userId":"<uuid>","email":"..."}}.
 *
 * <p>Seulement APRÈS le commit : si l'inscription est annulée, aucun e-mail de bienvenue n'est annoncé.
 * Si Kafka est indisponible, l'inscription reste valide ; l'échec est journalisé (sans l'e-mail) et la
 * notification de bienvenue est perdue. Pas de boîte d'envoi (outbox) à ce stade : notification non critique.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserEventsPublisher {

    public static final String TOPIC = "user.registered";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserRegistered(UserRegistered event) {
        String userId = event.userId().toString();
        try {
            Map<String, String> body = new LinkedHashMap<>();
            body.put("userId", userId);
            body.put("email", event.email());
            kafkaTemplate.send(TOPIC, userId, objectMapper.writeValueAsString(body))
                    .whenComplete((result, error) -> {
                        if (error != null) {
                            log.warn("user.registered not delivered for user {}: {}", userId, error.toString());
                        }
                    });
        } catch (RuntimeException e) {
            // L'inscription est déjà validée : on ne la fait pas échouer pour une notification
            log.warn("user.registered not sent for user {}: {}", userId, e.toString());
        }
    }
}
