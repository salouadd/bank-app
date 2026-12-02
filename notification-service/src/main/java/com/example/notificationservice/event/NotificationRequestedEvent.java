// event/NotificationRequestedEvent.java
package com.example.notificationservice.event;
import java.util.Map;
public record NotificationRequestedEvent(String userId, String template, Map<String, Object> data) {}