package com.banking.corebanking.account;

import com.banking.corebanking.exception.AccountNotActiveException;
import com.banking.corebanking.exception.InsufficientFundsException;
import com.banking.corebanking.exception.InvalidAccountStatusTransitionException;
import com.banking.corebanking.exception.ResourceNotFoundException;
import com.banking.corebanking.idempotency.IdempotencyService;
import com.banking.corebanking.ledger.LedgerService;
import com.banking.corebanking.transaction.Transaction;
import com.banking.corebanking.transaction.TransactionRepository;
import com.banking.corebanking.transaction.TransactionRequest;
import com.banking.corebanking.transaction.TransactionResponse;
import com.banking.corebanking.transaction.TransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final IdempotencyService idempotencyService;

    public AccountService(AccountRepository accountRepository, TransactionRepository transactionRepository,
                          LedgerService ledgerService, IdempotencyService idempotencyService) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerService = ledgerService;
        this.idempotencyService = idempotencyService;
    }

    @Transactional
    public AccountResponse create(AccountRequest request) {
        String accountNumber = normalizeAccountNumber(request.accountNumber());
        if (accountRepository.existsByAccountNumber(accountNumber)) {
            throw new org.springframework.dao.DuplicateKeyException("Account number already exists");
        }
        return AccountResponse.from(accountRepository.save(new Account(accountNumber, request.customerId(),
                request.accountType(), request.currency())));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> findAll() {
        return accountRepository.findAll().stream().map(AccountResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse findById(UUID id) {
        return AccountResponse.from(getAccount(id));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> findByCustomerId(UUID customerId) {
        return accountRepository.findByCustomerId(customerId).stream().map(AccountResponse::from).toList();
    }

    /**
     * Recherche par numéro de compte (= IBAN). Espaces retirés et majuscules, comme le stocke le contrat
     * (CONTRAT.md §7) : "fr76 3000 ..." et "FR763000..." désignent le même compte. Utilisé par Payments.
     */
    @Transactional(readOnly = true)
    public AccountResponse findByAccountNumber(String accountNumber) {
        String normalized = normalizeAccountNumber(accountNumber);
        return accountRepository.findByAccountNumber(normalized)
                .map(AccountResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + normalized));
    }

    public static String normalizeAccountNumber(String accountNumber) {
        return accountNumber == null ? "" : accountNumber.replaceAll("\\s+", "").toUpperCase(java.util.Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public AccountBalanceResponse getBalance(UUID id) {
        return AccountBalanceResponse.from(getAccount(id));
    }

    /**
     * Met à jour le statut d'un compte en respectant les transitions autorisées :
     * <ul>
     *   <li>ACTIVE → BLOCKED ou CLOSED</li>
     *   <li>BLOCKED → ACTIVE ou CLOSED</li>
     *   <li>CLOSED → terminal, aucune transition possible</li>
     * </ul>
     * Un compte ne peut être fermé que si son solde est nul.
     */
    @Transactional
    public AccountResponse updateStatus(UUID id, AccountStatus newStatus) {
        Account account = getAccount(id);
        AccountStatus current = account.getStatus();

        // Transitions invalides
        if (current == AccountStatus.CLOSED) {
            throw new InvalidAccountStatusTransitionException(
                    "Account " + id + " is already CLOSED and cannot be transitioned");
        }
        if (current == newStatus) {
            // Idempotent : retourner l'état actuel sans erreur
            return AccountResponse.from(account);
        }
        if (newStatus == AccountStatus.CLOSED && account.getBalance().compareTo(BigDecimal.ZERO) != 0) {
            throw new InvalidAccountStatusTransitionException(
                    "Account " + id + " cannot be closed because its balance is not zero");
        }

        account.setStatus(newStatus);
        return AccountResponse.from(accountRepository.save(account));
    }

    /**
     * Dépôt avec idempotence optionnelle.
     * Si idempotencyKey est null ou vide, le comportement V1 est préservé.
     */
    @Transactional
    public TransactionResponse deposit(UUID id, TransactionRequest request, String idempotencyKey) {
        validatePositiveAmount(request.amount());
        String body = id + ":DEPOSIT:" + request.amount() + ":" + request.description();

        UUID resultId = idempotencyService.executeIdempotent(idempotencyKey, "DEPOSIT", body, () -> {
            Account account = getActiveAccountForUpdate(id);
            account.setBalance(account.getBalance().add(request.amount()));
            accountRepository.save(account);
            Transaction transaction = transactionRepository.save(new Transaction(account.getId(),
                    TransactionType.DEPOSIT, request.amount(), request.description()));
            ledgerService.record(account, transaction, request.description());
            return transaction.getId();
        });

        return TransactionResponse.from(transactionRepository.findById(resultId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found: " + resultId)));
    }

    /** Compatibilité V1 : dépôt sans idempotence. */
    @Transactional
    public TransactionResponse deposit(UUID id, TransactionRequest request) {
        return deposit(id, request, null);
    }

    /**
     * Retrait avec idempotence optionnelle.
     * Si idempotencyKey est null ou vide, le comportement V1 est préservé.
     */
    @Transactional
    public TransactionResponse withdraw(UUID id, TransactionRequest request, String idempotencyKey) {
        validatePositiveAmount(request.amount());
        String body = id + ":WITHDRAWAL:" + request.amount() + ":" + request.description();

        UUID resultId = idempotencyService.executeIdempotent(idempotencyKey, "WITHDRAWAL", body, () -> {
            Account account = getActiveAccountForUpdate(id);
            if (account.getBalance().compareTo(request.amount()) < 0) {
                throw new InsufficientFundsException("Withdrawal amount exceeds the available balance");
            }
            account.setBalance(account.getBalance().subtract(request.amount()));
            accountRepository.save(account);
            Transaction transaction = transactionRepository.save(new Transaction(account.getId(),
                    TransactionType.WITHDRAWAL, request.amount(), request.description()));
            ledgerService.record(account, transaction, request.description());
            return transaction.getId();
        });

        return TransactionResponse.from(transactionRepository.findById(resultId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found: " + resultId)));
    }

    /** Compatibilité V1 : retrait sans idempotence. */
    @Transactional
    public TransactionResponse withdraw(UUID id, TransactionRequest request) {
        return withdraw(id, request, null);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> getTransactions(UUID accountId) {
        getAccount(accountId);
        return transactionRepository.findByAccountIdOrderByCreatedAtDesc(accountId).stream()
                .map(TransactionResponse::from).toList();
    }

    // -------------------------------------------------------------------------

    private Account getAccount(UUID id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + id));
    }

    private Account getActiveAccountForUpdate(UUID id) {
        Account account = accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + id));
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountNotActiveException("Account is not active: " + id);
        }
        return account;
    }

    private void validatePositiveAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        if (amount.scale() > 2) {
            throw new IllegalArgumentException("Amount cannot have more than two decimal places");
        }
    }
}
