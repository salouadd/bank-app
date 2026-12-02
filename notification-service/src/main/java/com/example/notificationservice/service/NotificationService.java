package com.example.notificationservice.service;

import com.example.notificationservice.domain.Channel;
import com.example.notificationservice.domain.Notification;
import com.example.notificationservice.domain.NotificationStatus;
import com.example.notificationservice.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository repository;

    public void send(String userId, Channel channel, String content) {
        Notification n = Notification.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .channel(channel)
                .content(content)
                .status(NotificationStatus.PENDING)
                .createdAt(Instant.now())
                .build();
        repository.save(n);

        // MVP : "envoi" = log applicatif (prévu par le doc)
        log.info("Notification ENVOYÉE à l'utilisateur {} via {}", userId, channel);

        n.setStatus(NotificationStatus.SENT);
        repository.save(n);
    }
}