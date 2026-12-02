package com.digitalbank.payments.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.digitalbank.payments.transfer.TransferStatus;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;

/** Topics et corps attendus par Notification (PaymentCompletedEvent / PaymentFailedEvent, CONTRAT.md §6). */
class PaymentEventsPublisherTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final PaymentEventsPublisher publisher = new PaymentEventsPublisher(kafka);

    private final UUID paymentId = UUID.fromString("6f1c2c8e-8a43-4a77-9d1e-0c2b3f4a5b6c");
    private final UUID userId = UUID.fromString("0b2f6a4e-1c1d-4f3e-9d57-8a3c1f2e9b10");

    @Test
    void termine_paymentCompleted() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(new CompletableFuture<>());
        publisher.onPaymentFinished(new PaymentFinished(paymentId, userId, TransferStatus.COMPLETED, null));
        verify(kafka).send("payment.completed", userId.toString(),
                "{\"paymentId\":\"" + paymentId + "\",\"userId\":\"" + userId + "\",\"status\":\"COMPLETED\"}");
    }

    @Test
    void echoue_paymentFailedAvecLaRaison() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(new CompletableFuture<>());
        publisher.onPaymentFinished(new PaymentFinished(paymentId, userId, TransferStatus.FAILED, "REJECTED_BY_BANK"));
        verify(kafka).send("payment.failed", userId.toString(),
                "{\"paymentId\":\"" + paymentId + "\",\"userId\":\"" + userId + "\",\"reason\":\"REJECTED_BY_BANK\"}");
    }

    @Test
    void raisonEchappee() {
        String json = PaymentEventsPublisher.toJson(
                new PaymentFinished(paymentId, userId, TransferStatus.FAILED, "a\"b\\c\n"));
        assertThat(json).endsWith("\"reason\":\"a\\\"b\\\\c\\u000a\"}");
    }

    @Test
    void kafkaIndisponible_lePaiementNEchouePas() {
        when(kafka.send(anyString(), anyString(), anyString())).thenThrow(new RuntimeException("broker down"));
        assertThatCode(() -> publisher.onPaymentFinished(
                new PaymentFinished(paymentId, userId, TransferStatus.COMPLETED, null))).doesNotThrowAnyException();
    }
}
