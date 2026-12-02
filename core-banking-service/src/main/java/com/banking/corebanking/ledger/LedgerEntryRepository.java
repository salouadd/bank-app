package com.banking.corebanking.ledger;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    <S extends LedgerEntry> S save(S entry);

    List<LedgerEntry> findByLedgerTransactionId(UUID ledgerTransactionId);

    Page<LedgerEntry> findByAccountId(UUID accountId, Pageable pageable);
}
