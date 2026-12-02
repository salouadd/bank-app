package com.banking.corebanking.ledger;

import com.banking.corebanking.security.AccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Routes de consultation du ledger (lecture seule).
 * Aucune route d'écriture n'est exposée : le ledger est immuable.
 */
@RestController
@RequestMapping("/api/v2")
@Tag(name = "Ledger V2", description = "Consultation en lecture seule du grand livre comptable (V2)")
public class LedgerControllerV2 {

    private final LedgerQueryService ledgerQueryService;
    private final AccessGuard accessGuard;

    public LedgerControllerV2(LedgerQueryService ledgerQueryService, AccessGuard accessGuard) {
        this.ledgerQueryService = ledgerQueryService;
        this.accessGuard = accessGuard;
    }

    @GetMapping("/ledger/transactions/{id}")
    @Operation(summary = "Consulter une transaction ledger et ses écritures")
    public LedgerTransactionResponse findById(@PathVariable UUID id) {
        LedgerTransactionResponse transaction = ledgerQueryService.findById(id);
        // Visible si au moins une écriture touche un compte de l'appelant
        accessGuard.checkAnyAccount(transaction.entries().stream().map(LedgerEntryResponse::accountId).toList(),
                "Ledger transaction not found: " + id);
        return transaction;
    }

    @GetMapping("/accounts/{id}/ledger-entries")
    @Operation(summary = "Liste paginée des écritures ledger d'un compte")
    public Page<LedgerEntryResponse> findEntriesByAccount(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        accessGuard.checkAccount(id);
        return ledgerQueryService.findEntriesByAccount(id, page, size);
    }
}
