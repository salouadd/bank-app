package com.banking.corebanking.ledger;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransaction, UUID> {

    <S extends LedgerTransaction> S save(S transaction);

    Optional<LedgerTransaction> findById(UUID id);
}
