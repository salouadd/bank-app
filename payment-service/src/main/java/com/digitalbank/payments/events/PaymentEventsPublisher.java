package com.digitalbank.payments.events;

import com.digitalbank.payments.transfer.TransferStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envoie les événements de paiement à Notification (CONTRAT.md §6), clé = userId :
 * <ul>
 *   <li>{@code payment.completed} : {@code {"paymentId":"<uuid>","userId":"<uuid>","status":"COMPLETED"}}</li>
 *   <li>{@code payment.failed} : {@code {"paymentId":"<uuid>","userId":"<uuid>","reason":"..."}}</li>
 * </ul>
 * Seulement après le commit (ou tout de suite si l'état a été enregistré hors transaction). Kafka indisponible :
 * le paiement n'est pas affecté, l'échec est journalisé et la notification est perdue (pas d'outbox à ce stade).
 */
@Component
public class PaymentEventsPublisher {

    public static final String COMPLETED = "payment.completed";
    public static final String FAILED = "payment.failed";

    private static final Logger log = LoggerFactory.getLogger(PaymentEventsPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;

    public PaymentEventsPublisher(KafkaTemplate<String, String> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPaymentFinished(PaymentFinished event) {
        String topic = event.status() == TransferStatus.COMPLETED ? COMPLETED : FAILED;
        String userId = event.userId().toString();
        try {
            kafkaTemplate.send(topic, userId, toJson(event)).whenComplete((result, error) -> {
                if (error != null) {
                    log.warn("{} not delivered for payment {}: {}", topic, event.paymentId(), error.toString());
                }
            });
        } catch (RuntimeException e) {
            log.warn("{} not sent for payment {}: {}", topic, event.paymentId(), e.toString());
        }
    }

    /** JSON écrit à la main : uniquement des UUID et des codes, échappés par sécurité. */
    static String toJson(PaymentFinished event) {
        String common = "{\"paymentId\":\"" + event.paymentId() + "\",\"userId\":\"" + event.userId() + "\",";
        return event.status() == TransferStatus.COMPLETED
                ? common + "\"status\":\"COMPLETED\"}"
                : common + "\"reason\":\"" + escape(event.reason() == null ? "UNKNOWN" : event.reason()) + "\"}";
    }

    private static String escape(String value) {
        StringBuilder out = new StringBuilder();
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}
