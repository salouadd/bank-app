package com.banking.corebanking.transaction;

import com.banking.corebanking.security.AccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v2")
@Tag(name = "Transactions V2", description = "Historique paginé et filtré des transactions (V2)")
public class TransactionControllerV2 {

    private final TransactionServiceV2 transactionServiceV2;
    private final AccessGuard accessGuard;

    public TransactionControllerV2(TransactionServiceV2 transactionServiceV2, AccessGuard accessGuard) {
        this.transactionServiceV2 = transactionServiceV2;
        this.accessGuard = accessGuard;
    }

    @GetMapping("/transactions")
    @Operation(summary = "Liste paginée de toutes les transactions avec filtres optionnels")
    public Page<TransactionResponse> findAll(
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        // Un client doit préciser l'un de SES comptes ; seul le back-office peut lister toutes les transactions
        if (!accessGuard.isPrivileged()) {
            if (accountId == null) {
                throw new IllegalArgumentException("accountId is required");
            }
            accessGuard.checkAccount(accountId);
        }
        return transactionServiceV2.findWithFilters(accountId, type, from, to, page, size);
    }

    @GetMapping("/accounts/{id}/transactions")
    @Operation(summary = "Liste paginée des transactions d'un compte avec filtres optionnels")
    public Page<TransactionResponse> findByAccount(
            @PathVariable UUID id,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        accessGuard.checkAccount(id);
        return transactionServiceV2.findWithFilters(id, type, from, to, page, size);
    }
}
