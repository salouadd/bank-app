package com.banking.corebanking.ledger;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.AccountType;
import com.banking.corebanking.account.CurrencyCode;
import com.banking.corebanking.transaction.Transaction;
import com.banking.corebanking.transaction.TransactionType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private LedgerTransactionRepository ledgerTransactionRepository;
    @Mock
    private LedgerEntryRepository ledgerEntryRepository;
    @InjectMocks
    private LedgerService ledgerService;

    @Test
    void everyFinancialOperationCreatesBalancedEntries() {
        when(ledgerTransactionRepository.save(any(LedgerTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        List<LedgerEntry> storedEntries = new ArrayList<>();
        when(ledgerEntryRepository.save(any(LedgerEntry.class))).thenAnswer(invocation -> {
            LedgerEntry entry = invocation.getArgument(0);
            storedEntries.add(entry);
            return entry;
        });

        Account account = new Account("MA003", UUID.randomUUID(), AccountType.CHECKING, CurrencyCode.MAD);
        BigDecimal amount = new BigDecimal("125.50");
        ledgerService.record(account, new Transaction(account.getId(), TransactionType.DEPOSIT,
                amount, "Deposit"), "Deposit");
        ledgerService.record(account, new Transaction(account.getId(), TransactionType.WITHDRAWAL,
                amount, "Withdrawal"), "Withdrawal");

        assertEquals(4, storedEntries.size());
        for (int index = 0; index < storedEntries.size(); index += 2) {
            List<LedgerEntry> operationEntries = storedEntries.subList(index, index + 2);
            BigDecimal debits = operationEntries.stream().filter(entry -> entry.getEntryType() == EntryType.DEBIT)
                    .map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal credits = operationEntries.stream().filter(entry -> entry.getEntryType() == EntryType.CREDIT)
                    .map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertEquals(debits, credits);
            assertEquals(amount, debits);
        }
        verify(ledgerTransactionRepository, org.mockito.Mockito.times(2)).save(any(LedgerTransaction.class));
    }

    /** Test 7 : Débits = crédits pour les virements (recordTransfer). */
    @Test
    void transferLedgerEntry_isBalanced() {
        when(ledgerTransactionRepository.save(any(LedgerTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        List<LedgerEntry> storedEntries = new ArrayList<>();
        when(ledgerEntryRepository.save(any(LedgerEntry.class))).thenAnswer(invocation -> {
            LedgerEntry entry = invocation.getArgument(0);
            storedEntries.add(entry);
            return entry;
        });

        UUID transferId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID destId = UUID.randomUUID();
        BigDecimal amount = new BigDecimal("500.00");

        ledgerService.recordTransfer(transferId, sourceId, destId, amount, "Transfer");

        assertEquals(2, storedEntries.size());
        BigDecimal debits = storedEntries.stream()
                .filter(e -> e.getEntryType() == EntryType.DEBIT)
                .map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credits = storedEntries.stream()
                .filter(e -> e.getEntryType() == EntryType.CREDIT)
                .map(LedgerEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        assertEquals(debits, credits);
        assertEquals(amount, debits);
        // Vérifier la direction : source=DEBIT, dest=CREDIT
        assertEquals(EntryType.DEBIT, storedEntries.stream()
                .filter(e -> e.getAccountId().equals(sourceId)).findFirst().orElseThrow().getEntryType());
        assertEquals(EntryType.CREDIT, storedEntries.stream()
                .filter(e -> e.getAccountId().equals(destId)).findFirst().orElseThrow().getEntryType());
    }
}
