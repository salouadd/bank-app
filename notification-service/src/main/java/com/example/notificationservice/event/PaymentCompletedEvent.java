package com.example.notificationservice.event;

public record PaymentCompletedEvent(
        String paymentId,
        String userId,
        String status
) {}