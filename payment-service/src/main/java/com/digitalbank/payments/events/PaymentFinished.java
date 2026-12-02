package com.digitalbank.payments.events;

import com.digitalbank.payments.transfer.TransferStatus;
import java.util.UUID;

/**
 * Événement applicatif : un ordre de paiement est terminé (COMPLETED ou FAILED).
 * Envoyé sur Kafka après le commit par {@link PaymentEventsPublisher}.
 */
public record PaymentFinished(UUID paymentId, UUID userId, TransferStatus status, String reason) {
}
