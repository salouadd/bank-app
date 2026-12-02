package com.example.notificationservice.listener;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.event.FraudDetectedEvent;
import com.example.notificationservice.service.NotificationService;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class FraudEventListener {

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @KafkaListener(topics = "fraud.detected", groupId = "notification-service")
    public void onFraudDetected(String message) throws Exception {
        FraudDetectedEvent event = objectMapper.readValue(message, FraudDetectedEvent.class);
        log.info("Événement reçu : fraud.detected -> {}", event);
        // Règle sécurité : on alerte sans détailler les règles de détection ni de montant
        notificationService.send(event.userId(), Channel.EMAIL,
                "Une activité suspecte a été détectée sur votre compte. Notre équipe vérifie la transaction.");
    }
}