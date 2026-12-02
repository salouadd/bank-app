package com.banking.corebanking.ledger;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record LedgerTransactionResponse(
        UUID id,
        String reference,
        LedgerTransactionType transactionType,
        String description,
        Instant createdAt,
        List<LedgerEntryResponse> entries
) {
    public static LedgerTransactionResponse from(LedgerTransaction lt, List<LedgerEntry> entries) {
        return new LedgerTransactionResponse(
                lt.getId(),
                lt.getReference(),
                lt.getTransactionType(),
                lt.getDescription(),
                lt.getCreatedAt(),
                entries.stream().map(LedgerEntryResponse::from).toList()
        );
    }
}
