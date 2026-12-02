// event/CardBlockedEvent.java
package com.example.notificationservice.event;
public record CardBlockedEvent(String cardId, String userId, String reason) {}