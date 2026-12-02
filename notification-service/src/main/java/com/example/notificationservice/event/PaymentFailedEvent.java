// event/PaymentFailedEvent.java
package com.example.notificationservice.event;
public record PaymentFailedEvent(String paymentId, String userId, String reason) {}