package com.banking.corebanking.account;

import com.banking.corebanking.exception.ResourceNotFoundException;
import com.banking.corebanking.kyc.CustomerKycGuard;
import com.banking.corebanking.security.AccessGuard;
import com.banking.corebanking.transaction.TransactionRequest;
import com.banking.corebanking.transaction.TransactionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Routes des comptes. Qui peut appeler quoi : {@link com.banking.corebanking.config.SecurityConfig}.
 * Pour un client (ROLE_USER), chaque route lisant un compte vérifie d'abord qu'il lui appartient ({@link AccessGuard}).
 */
@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Account management and banking operations")
public class AccountController {

    private final AccountService accountService;
    private final AccessGuard accessGuard;
    private final CustomerKycGuard kycGuard;

    public AccountController(AccountService accountService, AccessGuard accessGuard, CustomerKycGuard kycGuard) {
        this.accountService = accountService;
        this.accessGuard = accessGuard;
        this.kycGuard = kycGuard;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a new account (back-office) — only for a customer whose KYC is verified")
    public AccountResponse create(@Valid @RequestBody AccountRequest request) {
        kycGuard.requireVerified(request.customerId());
        return accountService.create(request);
    }

    @GetMapping
    @Operation(summary = "List all accounts (back-office)")
    public List<AccountResponse> findAll() {
        return accountService.findAll();
    }

    @GetMapping("/me")
    @Operation(summary = "List the accounts of the authenticated user (claim userId of the JWT)")
    public List<AccountResponse> findMine() {
        return accountService.findByCustomerId(accessGuard.requireCurrentUserId());
    }

    @GetMapping("/by-number/{accountNumber}")
    @Operation(summary = "Find an account by its number (IBAN) — used by Payments")
    public AccountResponse findByAccountNumber(@PathVariable String accountNumber) {
        AccountResponse account = accountService.findByAccountNumber(accountNumber);
        if (!accessGuard.canAccessCustomer(account.customerId())) {
            // Même message qu'un compte inexistant : on ne révèle pas quels IBAN existent
            throw new ResourceNotFoundException("Account not found: " + account.accountNumber());
        }
        return account;
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get account details")
    public AccountResponse findById(@PathVariable UUID id) {
        accessGuard.checkAccount(id);
        return accountService.findById(id);
    }

    @GetMapping("/customer/{customerId}")
    @Operation(summary = "List accounts for a customer")
    public List<AccountResponse> findByCustomer(@PathVariable UUID customerId) {
        accessGuard.checkCustomer(customerId);
        return accountService.findByCustomerId(customerId);
    }

    @GetMapping("/{id}/balance")
    @Operation(summary = "Get account balance")
    public AccountBalanceResponse getBalance(@PathVariable UUID id) {
        accessGuard.checkAccount(id);
        return accountService.getBalance(id);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update account status (ADMIN) — ACTIVE→BLOCKED/CLOSED, BLOCKED→ACTIVE/CLOSED")
    public AccountResponse updateStatus(@PathVariable UUID id, @Valid @RequestBody AccountStatusRequest request) {
        return accountService.updateStatus(id, request.status());
    }

    @PostMapping("/{id}/deposit")
    @Operation(summary = "Deposit funds (back-office, optional Idempotency-Key)")
    public TransactionResponse deposit(
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransactionRequest request) {
        return accountService.deposit(id, request, idempotencyKey);
    }

    @PostMapping("/{id}/withdraw")
    @Operation(summary = "Withdraw funds (back-office, optional Idempotency-Key)")
    public TransactionResponse withdraw(
            @PathVariable UUID id,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransactionRequest request) {
        return accountService.withdraw(id, request, idempotencyKey);
    }

    @GetMapping("/{id}/transactions")
    @Operation(summary = "Get account transaction history (V1, deprecated: use /api/v2/accounts/{id}/transactions)")
    public List<TransactionResponse> getTransactions(@PathVariable UUID id) {
        accessGuard.checkAccount(id);
        return accountService.getTransactions(id);
    }
}
