// event/LoanApprovedEvent.java
package com.example.notificationservice.event;
import java.math.BigDecimal;
public record LoanApprovedEvent(String loanId, String userId, BigDecimal amount) {}