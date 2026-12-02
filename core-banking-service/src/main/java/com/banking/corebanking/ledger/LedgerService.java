package com.banking.corebanking.ledger;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.CurrencyCode;
import com.banking.corebanking.transaction.Transaction;
import com.banking.corebanking.transaction.TransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
public class LedgerService {

    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerService(LedgerTransactionRepository ledgerTransactionRepository,
                         LedgerEntryRepository ledgerEntryRepository) {
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    /** Enregistre un dépôt ou retrait V1/V2 dans le ledger. */
    @Transactional
    public void record(Account account, Transaction transaction, String description) {
        LedgerTransactionType ledgerType = switch (transaction.getTransactionType()) {
            case DEPOSIT -> LedgerTransactionType.DEPOSIT;
            case WITHDRAWAL -> LedgerTransactionType.WITHDRAWAL;
            default -> throw new IllegalArgumentException(
                    "Use recordTransfer() for transfer ledger entries");
        };

        LedgerTransaction ledgerTransaction = ledgerTransactionRepository.save(new LedgerTransaction(
                transaction.getId().toString(), ledgerType, description));

        UUID cashAccountId = bankCashAccountId(account.getCurrency());
        if (transaction.getTransactionType() == TransactionType.DEPOSIT) {
            ledgerEntryRepository.save(new LedgerEntry(ledgerTransaction.getId(), cashAccountId,
                    EntryType.DEBIT, transaction.getAmount()));
            ledgerEntryRepository.save(new LedgerEntry(ledgerTransaction.getId(), account.getId(),
                    EntryType.CREDIT, transaction.getAmount()));
        } else {
            ledgerEntryRepository.save(new LedgerEntry(ledgerTransaction.getId(), account.getId(),
                    EntryType.DEBIT, transaction.getAmount()));
            ledgerEntryRepository.save(new LedgerEntry(ledgerTransaction.getId(), cashAccountId,
                    EntryType.CREDIT, transaction.getAmount()));
        }
    }

    /**
     * Enregistre un virement dans le ledger :
     * - débit du compte source
     * - crédit du compte destinataire
     * Les deux écritures sont équilibrées.
     */
    @Transactional
    public void recordTransfer(UUID transferId, UUID sourceAccountId, UUID destinationAccountId,
                               java.math.BigDecimal amount, String description) {
        LedgerTransaction ledgerTransaction = ledgerTransactionRepository.save(
                new LedgerTransaction(transferId.toString(), LedgerTransactionType.TRANSFER, description));

        ledgerEntryRepository.save(new LedgerEntry(ledgerTransaction.getId(), sourceAccountId,
                EntryType.DEBIT, amount));
        ledgerEntryRepository.save(new LedgerEntry(ledgerTransaction.getId(), destinationAccountId,
                EntryType.CREDIT, amount));
    }

    public UUID bankCashAccountId(CurrencyCode currency) {
        return UUID.nameUUIDFromBytes(("BANK_CASH_" + currency.name()).getBytes(StandardCharsets.UTF_8));
    }
}
