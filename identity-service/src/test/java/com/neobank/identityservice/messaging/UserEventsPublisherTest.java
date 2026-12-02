package com.neobank.identityservice.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import tools.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;

/** Format de user.registered attendu par Notification (CONTRAT.md §6, UserRegisteredEvent). */
class UserEventsPublisherTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final UserEventsPublisher publisher = new UserEventsPublisher(kafka, objectMapper);

    @Test
    void cleUserIdEtCorpsJson() throws Exception {
        UUID userId = UUID.randomUUID();
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(new CompletableFuture<>());

        publisher.onUserRegistered(new UserRegistered(userId, "person@example.com"));

        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(kafka).send(eq("user.registered"), eq(userId.toString()), value.capture());
        assertThat(objectMapper.readValue(value.getValue(), Map.class))
                .containsExactlyInAnyOrderEntriesOf(Map.of("userId", userId.toString(), "email", "person@example.com"));
    }

    @Test
    void kafkaIndisponible_lInscriptionNEchouePas() {
        when(kafka.send(anyString(), anyString(), anyString())).thenThrow(new RuntimeException("broker down"));
        assertThatCode(() -> publisher.onUserRegistered(new UserRegistered(UUID.randomUUID(), "a@example.com")))
                .doesNotThrowAnyException();
    }
}
