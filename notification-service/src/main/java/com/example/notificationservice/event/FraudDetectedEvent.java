package com.example.notificationservice.event;

import java.util.List;

public record FraudDetectedEvent(
        String paymentId,
        String userId,
        String riskLevel,
        List<String> reasons
) {}