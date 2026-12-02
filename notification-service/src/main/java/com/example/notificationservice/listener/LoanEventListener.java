package com.example.notificationservice.listener;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.event.LoanApprovedEvent;
import com.example.notificationservice.event.LoanRejectedEvent;
import com.example.notificationservice.service.NotificationService;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class LoanEventListener {

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @KafkaListener(topics = "loan.approved", groupId = "notification-service")
    public void onLoanApproved(String message) throws Exception {
        LoanApprovedEvent event = objectMapper.readValue(message, LoanApprovedEvent.class);
        log.info("Événement reçu : loan.approved -> {}", event);
        // Règle sécurité : on ne met pas le montant exact dans le message
        notificationService.send(event.userId(), Channel.EMAIL,
                "Votre demande de crédit a été approuvée.");
    }

    @KafkaListener(topics = "loan.rejected", groupId = "notification-service")
    public void onLoanRejected(String message) throws Exception {
        LoanRejectedEvent event = objectMapper.readValue(message, LoanRejectedEvent.class);
        log.info("Événement reçu : loan.rejected -> {}", event);
        notificationService.send(event.userId(), Channel.EMAIL,
                "Votre demande de crédit n'a pas été acceptée.");
    }
}