package com.example.notificationservice.listener;
import com.example.notificationservice.event.PaymentFailedEvent;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.event.PaymentCompletedEvent;
import com.example.notificationservice.service.NotificationService;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventListener {

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @KafkaListener(topics = "payment.completed", groupId = "notification-service")
    public void onPaymentCompleted(String message) throws Exception {
        PaymentCompletedEvent event = objectMapper.readValue(message, PaymentCompletedEvent.class);
        log.info("Événement reçu : payment.completed -> {}", event);
        notificationService.send(event.userId(), Channel.EMAIL,
                "Votre paiement a été traité avec succès.");
    }


    @KafkaListener(topics = "payment.failed", groupId = "notification-service")
    public void onPaymentFailed(String message) throws Exception {
        PaymentFailedEvent event = objectMapper.readValue(message, PaymentFailedEvent.class);
        log.info("Événement reçu : payment.failed -> {}", event);
        notificationService.send(event.userId(), Channel.EMAIL,
                "Votre paiement n'a pas pu être traité. Veuillez réessayer.");
    }
}