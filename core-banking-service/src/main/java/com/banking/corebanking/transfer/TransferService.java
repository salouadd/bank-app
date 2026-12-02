package com.banking.corebanking.transfer;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.AccountRepository;
import com.banking.corebanking.account.AccountStatus;
import com.banking.corebanking.exception.AccountNotActiveException;
import com.banking.corebanking.exception.CurrencyMismatchException;
import com.banking.corebanking.exception.IdempotencyConflictException;
import com.banking.corebanking.exception.InsufficientFundsException;
import com.banking.corebanking.exception.ResourceNotFoundException;
import com.banking.corebanking.idempotency.IdempotencyRecord;
import com.banking.corebanking.idempotency.IdempotencyRepository;
import com.banking.corebanking.ledger.LedgerService;
import com.banking.corebanking.transaction.Transaction;
import com.banking.corebanking.transaction.TransactionRepository;
import com.banking.corebanking.transaction.TransactionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Service de virements V2.
 * <p>
 * Toutes les règles métier sont appliquées atomiquement dans une seule transaction DB.
 * Les comptes sont verrouillés dans l'ordre déterministe de leur UUID pour éviter
 * les interblocages.
 */
@Service
public class TransferService {

    private final TransferRepository transferRepository;
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerService ledgerService;
    private final IdempotencyRepository idempotencyRepository;

    public TransferService(TransferRepository transferRepository,
                           AccountRepository accountRepository,
                           TransactionRepository transactionRepository,
                           LedgerService ledgerService,
                           IdempotencyRepository idempotencyRepository) {
        this.transferRepository = transferRepository;
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.ledgerService = ledgerService;
        this.idempotencyRepository = idempotencyRepository;
    }

    @Transactional(readOnly = true)
    public TransferResponse findById(UUID id) {
        return TransferResponse.from(transferRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Transfer not found: " + id)));
    }

    @Transactional
    public TransferResponse createTransfer(String idempotencyKey, TransferRequest request) {
        // Idempotency-Key est obligatoire pour les virements
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required for transfers");
        }

        String requestHash = sha256(request.sourceAccountId() + ":" + request.destinationAccountId()
                + ":" + request.amount() + ":" + request.description());

        // Vérification d'idempotence (avant le verrou DB pour limiter la contention)
        Optional<IdempotencyRecord> existing =
                idempotencyRepository.findByIdempotencyKeyAndOperation(idempotencyKey, "TRANSFER");

        if (existing.isPresent()) {
            IdempotencyRecord record = existing.get();
            if (!record.getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(
                        "Idempotency key '" + idempotencyKey + "' was already used with a different request body");
            }
            // Même requête → retourner le virement initial
            return TransferResponse.from(transferRepository.findById(record.getResultId())
                    .orElseThrow(() -> new ResourceNotFoundException("Transfer result not found")));
        }

        // --- Validation des règles métier ---

        if (request.sourceAccountId().equals(request.destinationAccountId())) {
            throw new IdempotencyConflictException("Source and destination accounts must be different");
        }

        // Verrouillage déterministe : UUID le plus petit en premier
        UUID firstId, secondId;
        if (request.sourceAccountId().compareTo(request.destinationAccountId()) < 0) {
            firstId = request.sourceAccountId();
            secondId = request.destinationAccountId();
        } else {
            firstId = request.destinationAccountId();
            secondId = request.sourceAccountId();
        }

        Account first = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + firstId));
        Account second = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found: " + secondId));

        Account source = first.getId().equals(request.sourceAccountId()) ? first : second;
        Account destination = first.getId().equals(request.destinationAccountId()) ? first : second;

        if (source.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountNotActiveException("Source account is not active: " + source.getId());
        }
        if (destination.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountNotActiveException("Destination account is not active: " + destination.getId());
        }
        if (source.getCurrency() != destination.getCurrency()) {
            throw new CurrencyMismatchException(
                    "Accounts have different currencies: " + source.getCurrency() + " vs " + destination.getCurrency());
        }
        if (source.getBalance().compareTo(request.amount()) < 0) {
            throw new InsufficientFundsException("Insufficient funds in source account: " + source.getId());
        }

        // --- Exécution ---

        source.setBalance(source.getBalance().subtract(request.amount()));
        destination.setBalance(destination.getBalance().add(request.amount()));
        accountRepository.save(source);
        accountRepository.save(destination);

        Transfer transfer = transferRepository.save(new Transfer(
                idempotencyKey, source.getId(), destination.getId(),
                request.amount(), source.getCurrency(), request.description()));

        String transferRef = transfer.getId().toString();

        // Historique : TRANSFER_DEBIT sur la source, TRANSFER_CREDIT sur la destination
        transactionRepository.save(new Transaction(source.getId(), TransactionType.TRANSFER_DEBIT,
                request.amount(), request.description(), transferRef));
        transactionRepository.save(new Transaction(destination.getId(), TransactionType.TRANSFER_CREDIT,
                request.amount(), request.description(), transferRef));

        // Ledger : une transaction TRANSFER avec débit source + crédit destination
        ledgerService.recordTransfer(transfer.getId(), source.getId(), destination.getId(),
                request.amount(), request.description());

        // Enregistrement de la clé d'idempotence
        idempotencyRepository.save(new IdempotencyRecord(idempotencyKey, "TRANSFER", requestHash, transfer.getId()));

        return TransferResponse.from(transfer);
    }

    // -------------------------------------------------------------------------

    private static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
