package com.neobank.identityservice.messaging;

import java.util.UUID;

/**
 * Événement applicatif : un utilisateur vient d'être inscrit. Publié dans la transaction d'inscription,
 * envoyé sur Kafka seulement après le commit ({@link UserEventsPublisher}).
 */
public record UserRegistered(UUID userId, String email) {
}
