package com.banking.corebanking.transaction;

import com.banking.corebanking.security.AccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "Transactions", description = "Financial transaction history")
public class TransactionController {

    private final TransactionService transactionService;
    private final AccessGuard accessGuard;

    public TransactionController(TransactionService transactionService, AccessGuard accessGuard) {
        this.transactionService = transactionService;
        this.accessGuard = accessGuard;
    }

    @GetMapping
    @Operation(summary = "List all transactions (back-office)")
    public List<TransactionResponse> findAll() {
        return transactionService.findAll();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get transaction details")
    public TransactionResponse findById(@PathVariable UUID id) {
        TransactionResponse transaction = transactionService.findById(id);
        accessGuard.checkAnyAccount(java.util.List.of(transaction.accountId()), "Transaction not found: " + id);
        return transaction;
    }
}
