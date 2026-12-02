package com.example.notificationservice.listener;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.event.CardBlockedEvent;
import com.example.notificationservice.service.NotificationService;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CardEventListener {

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @KafkaListener(topics = "card.blocked", groupId = "notification-service")
    public void onCardBlocked(String message) throws Exception {
        CardBlockedEvent event = objectMapper.readValue(message, CardBlockedEvent.class);
        log.info("Événement reçu : card.blocked -> {}", event);
        notificationService.send(event.userId(), Channel.SMS,
                "Votre carte a été bloquée. Contactez le support si vous n'êtes pas à l'origine de cette action.");
    }
}