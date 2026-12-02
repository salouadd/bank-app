package com.banking.corebanking.transaction;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID>,
        JpaSpecificationExecutor<Transaction> {
    List<Transaction> findByAccountIdOrderByCreatedAtDesc(UUID accountId);

    /** Entrées d'argent d'un client depuis une date, pour le Coach (étape 8). */
    List<Transaction> findByAccountIdInAndTransactionTypeInAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            Collection<UUID> accountIds, Collection<TransactionType> types, Instant since, Pageable page);
}
