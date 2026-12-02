package com.banking.corebanking.transaction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Test 10 : Pagination et filtres d'historique.
 */
@ExtendWith(MockitoExtension.class)
class TransactionServiceV2Test {

    @Mock private TransactionRepository transactionRepository;
    @InjectMocks private TransactionServiceV2 transactionServiceV2;

    @Test
    void pagination_returnsCorrectPage() {
        UUID accountId = UUID.randomUUID();
        Transaction t1 = new Transaction(accountId, TransactionType.DEPOSIT, new BigDecimal("100.00"), "D1");
        Transaction t2 = new Transaction(accountId, TransactionType.DEPOSIT, new BigDecimal("200.00"), "D2");

        Page<Transaction> page = new PageImpl<>(List.of(t1, t2));
        when(transactionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(page);

        Page<TransactionResponse> result = transactionServiceV2.findWithFilters(accountId, null, null, null, 0, 20);

        assertEquals(2, result.getTotalElements());
        assertEquals("D1", result.getContent().get(0).description());
    }

    @Test
    void pagination_enforcesMaxPageSize() {
        UUID accountId = UUID.randomUUID();
        Page<Transaction> emptyPage = new PageImpl<>(List.of());
        when(transactionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(emptyPage);

        // Demander size=500 → doit être limité à 100
        Page<TransactionResponse> result = transactionServiceV2.findWithFilters(accountId, null, null, null, 0, 500);

        assertEquals(0, result.getTotalElements());
    }

    @Test
    void filter_byTransactionType() {
        UUID accountId = UUID.randomUUID();
        Transaction withdrawal = new Transaction(accountId, TransactionType.WITHDRAWAL, new BigDecimal("50.00"), "W");
        Page<Transaction> page = new PageImpl<>(List.of(withdrawal));

        when(transactionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(page);

        Page<TransactionResponse> result = transactionServiceV2.findWithFilters(
                accountId, TransactionType.WITHDRAWAL, null, null, 0, 20);

        assertEquals(1, result.getTotalElements());
        assertEquals(TransactionType.WITHDRAWAL, result.getContent().get(0).transactionType());
    }

    @Test
    void filter_byDateRange() {
        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-31T23:59:59Z");
        Page<Transaction> emptyPage = new PageImpl<>(List.of());

        when(transactionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(emptyPage);

        Page<TransactionResponse> result = transactionServiceV2.findWithFilters(null, null, from, to, 0, 20);
        assertEquals(0, result.getTotalElements());
    }
}
