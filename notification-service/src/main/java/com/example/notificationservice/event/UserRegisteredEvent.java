// event/UserRegisteredEvent.java
package com.example.notificationservice.event;
public record UserRegisteredEvent(String userId, String email) {}