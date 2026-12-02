package com.example.notificationservice.listener;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.service.NotificationService;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PaymentEventListenerTest {

    @Mock
    NotificationService notificationService;

    PaymentEventListener listener;

    @BeforeEach
    void setup() {
        listener = new PaymentEventListener(new JsonMapper(), notificationService);
    }

    @Test
    void notifie_a_partir_de_paymentCompleted() throws Exception {
        String message = """
                { "paymentId": "pay-1", "userId": "user-1", "status": "COMPLETED" }
                """;

        listener.onPaymentCompleted(message);

        verify(notificationService).send(
                eq("user-1"),
                eq(Channel.EMAIL),
                argThat(content -> !content.contains("solde") && !content.isBlank())
        );
    }
}