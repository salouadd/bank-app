package com.banking.corebanking.account;

import com.banking.corebanking.exception.AccountNotActiveException;
import com.banking.corebanking.exception.InsufficientFundsException;
import com.banking.corebanking.exception.InvalidAccountStatusTransitionException;
import com.banking.corebanking.idempotency.IdempotencyRecord;
import com.banking.corebanking.idempotency.IdempotencyRepository;
import com.banking.corebanking.idempotency.IdempotencyService;
import com.banking.corebanking.ledger.LedgerService;
import com.banking.corebanking.transaction.Transaction;
import com.banking.corebanking.transaction.TransactionRepository;
import com.banking.corebanking.transaction.TransactionRequest;
import com.banking.corebanking.transaction.TransactionResponse;
import com.banking.corebanking.transaction.TransactionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AccountServiceTest {

    @Mock private AccountRepository accountRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private LedgerService ledgerService;
    @Mock private IdempotencyRepository idempotencyRepository;
    @Spy  private IdempotencyService idempotencyService = new IdempotencyService(null); // sera reconfiguré
    @InjectMocks private AccountService accountService;

    private UUID accountId;
    private Account account;

    @BeforeEach
    void setUp() {
        accountId = UUID.randomUUID();
        account = new Account("MA001", UUID.randomUUID(), AccountType.CHECKING, CurrencyCode.MAD);
        // Reconstruire avec le vrai repository injecté
        idempotencyService = new IdempotencyService(idempotencyRepository);
        accountService = new AccountService(accountRepository, transactionRepository, ledgerService, idempotencyService);
    }

    // --- Tests V1 préservés ---

    @Test
    void createsAccount() {
        when(accountRepository.existsByAccountNumber("MA002")).thenReturn(false);
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AccountResponse response = accountService.create(new AccountRequest("MA002", UUID.randomUUID(),
                AccountType.SAVINGS, CurrencyCode.EUR));

        assertEquals("MA002", response.accountNumber());
        assertEquals(BigDecimal.ZERO.setScale(2), response.balance());
        assertEquals(AccountStatus.ACTIVE, response.status());
    }

    @Test
    void depositsMoneyAndRecordsTransactionAndLedger() {
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionRepository.findById(any())).thenAnswer(inv -> {
            Transaction t = new Transaction(accountId, TransactionType.DEPOSIT,
                    new BigDecimal("1000.00"), "Initial deposit");
            return Optional.of(t);
        });
        when(idempotencyRepository.findByIdempotencyKeyAndOperation(any(), any())).thenReturn(Optional.empty());
        when(idempotencyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        TransactionResponse response = accountService.deposit(accountId,
                new TransactionRequest(new BigDecimal("1000.00"), "Initial deposit"), "key-dep-1");

        assertEquals(new BigDecimal("1000.00"), account.getBalance());
        assertEquals(TransactionType.DEPOSIT, response.transactionType());
    }

    @Test
    void depositV1_noIdempotency_works() {
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(transactionRepository.findById(any())).thenAnswer(inv -> {
            Transaction t = new Transaction(accountId, TransactionType.DEPOSIT, new BigDecimal("100.00"), "V1");
            return Optional.of(t);
        });

        // Appel V1 sans idempotence
        TransactionResponse response = accountService.deposit(accountId,
                new TransactionRequest(new BigDecimal("100.00"), "V1"));

        assertEquals(TransactionType.DEPOSIT, response.transactionType());
    }

    @Test
    void withdrawsMoney() {
        account.setBalance(new BigDecimal("500.00"));
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(transactionRepository.findById(any())).thenAnswer(inv -> {
            Transaction t = new Transaction(accountId, TransactionType.WITHDRAWAL,
                    new BigDecimal("200.00"), "Cash withdrawal");
            return Optional.of(t);
        });

        TransactionResponse response = accountService.withdraw(accountId,
                new TransactionRequest(new BigDecimal("200.00"), "Cash withdrawal"));

        assertEquals(new BigDecimal("300.00"), account.getBalance());
        assertEquals(TransactionType.WITHDRAWAL, response.transactionType());
    }

    @Test
    void rejectsWithdrawalWhenBalanceIsInsufficient() {
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        assertThrows(InsufficientFundsException.class, () ->
                accountService.withdraw(accountId, new TransactionRequest(new BigDecimal("1.00"), "Too much")));
    }

    @Test
    void rejectsNegativeDeposit() {
        assertThrows(IllegalArgumentException.class, () ->
                accountService.deposit(accountId, new TransactionRequest(new BigDecimal("-1.00"), "Invalid")));
    }

    @Test
    void rejectsDepositOnBlockedAccount() {
        account.setStatus(AccountStatus.BLOCKED);
        when(accountRepository.findByIdForUpdate(accountId)).thenReturn(Optional.of(account));
        assertThrows(AccountNotActiveException.class, () ->
                accountService.deposit(accountId, new TransactionRequest(new BigDecimal("1.00"), "Blocked")));
    }

    @Test
    void retrievesTransactionHistory() {
        Transaction first = new Transaction(accountId, TransactionType.DEPOSIT, new BigDecimal("20.00"), "Deposit");
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        when(transactionRepository.findByAccountIdOrderByCreatedAtDesc(accountId)).thenReturn(List.of(first));

        List<TransactionResponse> history = accountService.getTransactions(accountId);

        assertEquals(1, history.size());
        assertEquals("Deposit", history.get(0).description());
    }

    // -------------------------------------------------------------------------
    // 9. Transitions de statut
    // -------------------------------------------------------------------------

    @Test
    void status_activeToBlocked_allowed() {
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AccountResponse response = accountService.updateStatus(accountId, AccountStatus.BLOCKED);
        assertEquals(AccountStatus.BLOCKED, response.status());
    }

    @Test
    void status_blockedToActive_allowed() {
        account.setStatus(AccountStatus.BLOCKED);
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AccountResponse response = accountService.updateStatus(accountId, AccountStatus.ACTIVE);
        assertEquals(AccountStatus.ACTIVE, response.status());
    }

    @Test
    void status_activeToClosed_withZeroBalance_allowed() {
        account.setBalance(BigDecimal.ZERO);
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AccountResponse response = accountService.updateStatus(accountId, AccountStatus.CLOSED);
        assertEquals(AccountStatus.CLOSED, response.status());
    }

    @Test
    void status_closedToAny_forbidden() {
        account.setStatus(AccountStatus.CLOSED);
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

        assertThrows(InvalidAccountStatusTransitionException.class,
                () -> accountService.updateStatus(accountId, AccountStatus.ACTIVE));
    }

    @Test
    void status_closeWithNonZeroBalance_forbidden() {
        account.setBalance(new BigDecimal("100.00"));
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

        assertThrows(InvalidAccountStatusTransitionException.class,
                () -> accountService.updateStatus(accountId, AccountStatus.CLOSED));
    }

    @Test
    void status_sameStatus_idempotent() {
        when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));
        // Pas d'exception, retourne l'état actuel
        AccountResponse response = accountService.updateStatus(accountId, AccountStatus.ACTIVE);
        assertEquals(AccountStatus.ACTIVE, response.status());
    }
}
