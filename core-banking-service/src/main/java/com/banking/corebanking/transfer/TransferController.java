package com.banking.corebanking.transfer;

import com.banking.corebanking.account.AccountResponse;
import com.banking.corebanking.account.AccountService;
import com.banking.corebanking.exception.ResourceNotFoundException;
import com.banking.corebanking.security.AccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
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
 * Virements. Bloqués au gateway pour les clients (CONTRAT.md §4.7) : seul Payments les appelle, sur le réseau
 * interne, en retransmettant le JWT de l'utilisateur (ou, pour un remboursement SEPA, avec son compte de service).
 */
@RestController
@RequestMapping("/api/v2/transfers")
@Tag(name = "Transfers V2", description = "Virements entre comptes (V2)")
public class TransferController {

    private final TransferService transferService;
    private final AccountService accountService;
    private final AccessGuard accessGuard;
    private final String sepaOutgoingAccountNumber;

    public TransferController(TransferService transferService, AccountService accountService, AccessGuard accessGuard,
                              @Value("${banking.technical-accounts.sepa-outgoing}") String sepaOutgoingAccountNumber) {
        this.transferService = transferService;
        this.accountService = accountService;
        this.accessGuard = accessGuard;
        this.sepaOutgoingAccountNumber = AccountService.normalizeAccountNumber(sepaOutgoingAccountNumber);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Effectuer un virement entre deux comptes",
            description = "Idempotency-Key obligatoire. Même clé + même corps → résultat initial. Même clé + corps différent → 409.")
    public TransferResponse createTransfer(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        // Un client ne débite que SON compte (Payments retransmet le JWT de l'utilisateur)
        accessGuard.checkAccount(request.sourceAccountId());
        return transferService.createTransfer(idempotencyKey, request);
    }

    @PostMapping("/by-account-number")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Virement désigné par numéros de compte (IBAN) — utilisé par Payments",
            description = "Le compte source doit appartenir à l'appelant. Le compte de service de Payments ne peut "
                    + "débiter que le compte technique SEPA sortant (remboursement d'un virement rejeté).")
    public TransferResponse createTransferByAccountNumber(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody TransferByAccountNumberRequest request) {
        UUID sourceId = resolveSource(request.sourceAccountNumber());
        UUID destinationId = accountService.findByAccountNumber(request.destinationAccountNumber()).id();
        return transferService.createTransfer(idempotencyKey,
                new TransferRequest(sourceId, destinationId, request.amount(), request.description()));
    }

    /** Compte source autorisé pour l'appelant, sinon 404 identique à un compte inexistant. */
    private UUID resolveSource(String accountNumber) {
        AccountResponse source = accountService.findByAccountNumber(accountNumber);
        boolean allowed = accessGuard.isPaymentService()
                ? source.accountNumber().equals(sepaOutgoingAccountNumber)
                : accessGuard.canAccessCustomer(source.customerId());
        if (!allowed) {
            throw new ResourceNotFoundException("Account not found: " + source.accountNumber());
        }
        return source.id();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter un virement par son identifiant")
    public TransferResponse findById(@PathVariable UUID id) {
        TransferResponse transfer = transferService.findById(id);
        accessGuard.checkAnyAccount(List.of(transfer.sourceAccountId(), transfer.destinationAccountId()),
                "Transfer not found: " + id);
        return transfer;
    }
}
