package com.banking.corebanking.transfer;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.AccountRepository;
import com.banking.corebanking.account.AccountStatus;
import com.banking.corebanking.account.AccountType;
import com.banking.corebanking.account.CurrencyCode;
import com.banking.corebanking.exception.AccountNotActiveException;
import com.banking.corebanking.exception.CurrencyMismatchException;
import com.banking.corebanking.exception.IdempotencyConflictException;
import com.banking.corebanking.exception.InsufficientFundsException;
import com.banking.corebanking.idempotency.IdempotencyRecord;
import com.banking.corebanking.idempotency.IdempotencyRepository;
import com.banking.corebanking.ledger.LedgerService;
import com.banking.corebanking.transaction.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests unitaires pour TransferService.
 * Couvre les 10 scénarios requis par la spécification V2.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TransferServiceTest {

    @Mock private TransferRepository transferRepository;
    @Mock private AccountRepository accountRepository;
    @Mock private TransactionRepository transactionRepository;
    @Mock private LedgerService ledgerService;
    @Mock private IdempotencyRepository idempotencyRepository;
    @InjectMocks private TransferService transferService;

    // IDs fixes avec sourceId < destinationId (pour verrouillage déterministe)
    private static final UUID SOURCE_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID DEST_ID   = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private Account source;
    private Account destination;

    @BeforeEach
    void setUp() throws Exception {
        source = accountWithId(SOURCE_ID, "SRC-001", AccountType.CHECKING, CurrencyCode.MAD);
        source.setBalance(new BigDecimal("1000.00"));

        destination = accountWithId(DEST_ID, "DST-001", AccountType.CHECKING, CurrencyCode.MAD);
        destination.setBalance(new BigDecimal("200.00"));

        // Stubs génériques (lenient pour ne pas gêner les tests ciblés)
        when(idempotencyRepository.findByIdempotencyKeyAndOperation(any(), any()))
                .thenReturn(Optional.empty());
        when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(transactionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(idempotencyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(transferRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(accountRepository.findByIdForUpdate(SOURCE_ID)).thenReturn(Optional.of(source));
        when(accountRepository.findByIdForUpdate(DEST_ID)).thenReturn(Optional.of(destination));
    }

    // -------------------------------------------------------------------------
    // 1. Virement réussi — soldes mis à jour
    // -------------------------------------------------------------------------

    @Test
    void successfulTransfer_updatesBalances() {
        TransferRequest request = new TransferRequest(SOURCE_ID, DEST_ID,
                new BigDecimal("250.00"), "Test transfer");

        TransferResponse response = transferService.createTransfer("key-1", request);

        assertEquals(new BigDecimal("750.00"), source.getBalance());
        assertEquals(new BigDecimal("450.00"), destination.getBalance());
        assertEquals(TransferStatus.COMPLETED, response.status());
    }

    // -------------------------------------------------------------------------
    // 2. Virement refusé — fonds insuffisants
    // -------------------------------------------------------------------------

    @Test
    void insufficientFunds_throwsException() {
        source.setBalance(new BigDecimal("100.00"));

        assertThrows(InsufficientFundsException.class, () ->
                transferService.createTransfer("key-2",
                        new TransferRequest(SOURCE_ID, DEST_ID, new BigDecimal("500.00"), "Too much")));

        verify(transferRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // 3. Virement refusé — compte bloqué ou fermé
    // -------------------------------------------------------------------------

    @Test
    void blockedSourceAccount_throwsException() {
        source.setStatus(AccountStatus.BLOCKED);
        assertThrows(AccountNotActiveException.class, () ->
                transferService.createTransfer("key-3",
                        new TransferRequest(SOURCE_ID, DEST_ID, new BigDecimal("100.00"), "Blocked source")));
    }

    @Test
    void blockedDestinationAccount_throwsException() {
        destination.setStatus(AccountStatus.BLOCKED);
        assertThrows(AccountNotActiveException.class, () ->
                transferService.createTransfer("key-4",
                        new TransferRequest(SOURCE_ID, DEST_ID, new BigDecimal("100.00"), "Blocked dest")));
    }

    @Test
    void closedSourceAccount_throwsException() throws Exception {
        source.setStatus(AccountStatus.CLOSED);
        assertThrows(AccountNotActiveException.class, () ->
                transferService.createTransfer("key-5",
                        new TransferRequest(SOURCE_ID, DEST_ID, new BigDecimal("100.00"), "Closed")));
    }

    // -------------------------------------------------------------------------
    // 4. Virement refusé — devises différentes ou même compte
    // -------------------------------------------------------------------------

    @Test
    void differentCurrencies_throwsCurrencyMismatch() throws Exception {
        Account eurDest = accountWithId(DEST_ID, "EUR-001", AccountType.CHECKING, CurrencyCode.EUR);
        eurDest.setBalance(new BigDecimal("100.00"));
        when(accountRepository.findByIdForUpdate(DEST_ID)).thenReturn(Optional.of(eurDest));

        assertThrows(CurrencyMismatchException.class, () ->
                transferService.createTransfer("key-6",
                        new TransferRequest(SOURCE_ID, DEST_ID, new BigDecimal("100.00"), "Currency mismatch")));
    }

    @Test
    void sameSourceAndDestination_throwsConflict() {
        assertThrows(IdempotencyConflictException.class, () ->
                transferService.createTransfer("key-7",
                        new TransferRequest(SOURCE_ID, SOURCE_ID, new BigDecimal("100.00"), "Same account")));
    }

    // -------------------------------------------------------------------------
    // 5. Idempotence — même clé, même requête → une seule opération
    // -------------------------------------------------------------------------

    @Test
    void sameIdempotencyKey_sameRequest_returnsExistingResult() throws Exception {
        Transfer existingTransfer = new Transfer("key-8", SOURCE_ID, DEST_ID,
                new BigDecimal("100.00"), CurrencyCode.MAD, "Idempotent");

        String hash = sha256(SOURCE_ID + ":" + DEST_ID + ":" + "100.00" + ":" + "Idempotent");
        IdempotencyRecord existingRecord = new IdempotencyRecord("key-8", "TRANSFER", hash, existingTransfer.getId());

        when(idempotencyRepository.findByIdempotencyKeyAndOperation("key-8", "TRANSFER"))
                .thenReturn(Optional.of(existingRecord));
        when(transferRepository.findById(existingTransfer.getId()))
                .thenReturn(Optional.of(existingTransfer));

        TransferRequest request = new TransferRequest(SOURCE_ID, DEST_ID,
                new BigDecimal("100.00"), "Idempotent");
        TransferResponse response = transferService.createTransfer("key-8", request);

        // Aucun nouveau virement créé
        verify(transferRepository, never()).save(any());
        assertEquals(existingTransfer.getId(), response.id());
    }

    // -------------------------------------------------------------------------
    // 6. Idempotence — même clé, requête différente → 409
    // -------------------------------------------------------------------------

    @Test
    void sameIdempotencyKey_differentRequest_throwsConflict() {
        String differentHash = sha256("completely-different-hash-input");
        IdempotencyRecord existingRecord = new IdempotencyRecord("key-9", "TRANSFER", differentHash, UUID.randomUUID());

        when(idempotencyRepository.findByIdempotencyKeyAndOperation("key-9", "TRANSFER"))
                .thenReturn(Optional.of(existingRecord));

        assertThrows(IdempotencyConflictException.class, () ->
                transferService.createTransfer("key-9",
                        new TransferRequest(SOURCE_ID, DEST_ID, new BigDecimal("999.00"), "Different amount")));
    }

    // -------------------------------------------------------------------------
    // 7. Débits = crédits pour chaque virement
    // -------------------------------------------------------------------------

    @Test
    void transferLedger_debitsEqualCredits() {
        BigDecimal amount = new BigDecimal("350.00");

        transferService.createTransfer("key-10",
                new TransferRequest(SOURCE_ID, DEST_ID, amount, "Balanced ledger"));

        ArgumentCaptor<BigDecimal> amountCaptor = ArgumentCaptor.forClass(BigDecimal.class);
        verify(ledgerService).recordTransfer(any(), eq(SOURCE_ID), eq(DEST_ID),
                amountCaptor.capture(), any());
        assertEquals(amount, amountCaptor.getValue());
    }

    // -------------------------------------------------------------------------
    // 8. Annulation atomique si le ledger échoue
    // -------------------------------------------------------------------------

    @Test
    void ledgerFailure_rollsBackEntireTransfer() {
        doThrow(new RuntimeException("Ledger DB error"))
                .when(ledgerService).recordTransfer(any(), any(), any(), any(), any());

        assertThrows(RuntimeException.class, () ->
                transferService.createTransfer("key-11",
                        new TransferRequest(SOURCE_ID, DEST_ID, new BigDecimal("100.00"), "Will fail")));

        // La clé d'idempotence ne doit pas être persistée (rollback)
        verify(idempotencyRepository, never()).save(any());
    }

    // -------------------------------------------------------------------------
    // Helper — crée un Account avec un ID précis via reflection
    // -------------------------------------------------------------------------

    private static Account accountWithId(UUID id, String number, AccountType type, CurrencyCode currency)
            throws Exception {
        Account account = new Account(number, UUID.randomUUID(), type, currency);
        Field idField = Account.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(account, id);
        return account;
    }

    private static String sha256(String input) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
