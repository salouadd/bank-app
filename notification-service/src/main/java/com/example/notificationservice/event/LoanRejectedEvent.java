// event/LoanRejectedEvent.java
package com.example.notificationservice.event;
public record LoanRejectedEvent(String loanId, String userId, String reason) {}