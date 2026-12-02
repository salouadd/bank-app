package com.banking.corebanking.ledger;

import com.banking.corebanking.exception.ResourceNotFoundException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class LedgerQueryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerQueryService(LedgerTransactionRepository ledgerTransactionRepository,
                              LedgerEntryRepository ledgerEntryRepository) {
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional(readOnly = true)
    public LedgerTransactionResponse findById(UUID id) {
        LedgerTransaction lt = ledgerTransactionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ledger transaction not found: " + id));
        List<LedgerEntry> entries = ledgerEntryRepository.findByLedgerTransactionId(id);
        return LedgerTransactionResponse.from(lt, entries);
    }

    @Transactional(readOnly = true)
    public Page<LedgerEntryResponse> findEntriesByAccount(UUID accountId, int page, int size) {
        int effectiveSize = Math.min(size, MAX_PAGE_SIZE);
        return ledgerEntryRepository.findByAccountId(accountId, PageRequest.of(page, effectiveSize))
                .map(LedgerEntryResponse::from);
    }
}
