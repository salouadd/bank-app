package com.example.notificationservice.listener;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.event.NotificationRequestedEvent;
import com.example.notificationservice.service.NotificationService;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class GenericNotificationListener {

    private final ObjectMapper objectMapper;
    private final NotificationService notificationService;

    @KafkaListener(topics = "notification.requested", groupId = "notification-service")
    public void onNotificationRequested(String message) throws Exception {
        NotificationRequestedEvent event = objectMapper.readValue(message, NotificationRequestedEvent.class);
        log.info("Événement reçu : notification.requested -> template={}", event.template());
        notificationService.send(event.userId(), Channel.EMAIL,
                "Vous avez une nouvelle notification : " + event.template());
    }
}