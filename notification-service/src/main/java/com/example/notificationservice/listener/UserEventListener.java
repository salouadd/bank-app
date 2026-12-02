package com.example.notificationservice.listener;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.event.UserRegisteredEvent;
import com.example.notificationservice.service.NotificationService;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserEventListener {

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @KafkaListener(topics = "user.registered", groupId = "notification-service")
    public void onUserRegistered(String message) throws Exception {
        UserRegisteredEvent event = objectMapper.readValue(message, UserRegisteredEvent.class);
        log.info("Événement reçu : user.registered -> {}", event);
        notificationService.send(event.userId(), Channel.EMAIL,
                "Bienvenue ! Votre compte a été créé avec succès.");
    }
}