package com.banking.corebanking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.AccountRepository;
import com.banking.corebanking.account.AccountType;
import com.banking.corebanking.account.CurrencyCode;
import com.banking.corebanking.transaction.Transaction;
import com.banking.corebanking.transaction.TransactionRepository;
import com.banking.corebanking.transaction.TransactionType;
import com.banking.corebanking.transfer.Transfer;
import com.banking.corebanking.transfer.TransferRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

/** Entrées d'argent au format du Coach (TransactionFeedItem). */
class InflowServiceTest {

    private static final UUID ALICE = UUID.randomUUID();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final TransferRepository transfers = mock(TransferRepository.class);
    private final InflowService service = new InflowService(accounts, transactions, transfers, CLOCK);

    private Account aliceAccount;
    private Account employer;

    @BeforeEach
    void setUp() {
        aliceAccount = new Account("FR7630006000011234567890189", ALICE, AccountType.CHECKING, CurrencyCode.EUR);
        employer = new Account("FR7610107001011234567890129", UUID.randomUUID(), AccountType.CHECKING, CurrencyCode.EUR);
        when(accounts.findByCustomerId(ALICE)).thenReturn(List.of(aliceAccount));
        when(accounts.findById(employer.getId())).thenReturn(Optional.of(employer));
    }

    private static Transaction tx(TransactionType type, String amount, String description, String reference,
                                  String createdAt) {
        Transaction t = mock(Transaction.class);
        when(t.getId()).thenReturn(UUID.randomUUID());
        when(t.getTransactionType()).thenReturn(type);
        when(t.getAmount()).thenReturn(new BigDecimal(amount));
        when(t.getDescription()).thenReturn(description);
        when(t.getTransferReference()).thenReturn(reference);
        when(t.getCreatedAt()).thenReturn(Instant.parse(createdAt));
        return t;
    }

    @Test
    void virementRecu_contrepartieEgaleAuCompteEmetteur_depot_contrepartieEgaleAuLibelle() {
        UUID transferId = UUID.randomUUID();
        Transfer salary = mock(Transfer.class);
        when(salary.getSourceAccountId()).thenReturn(employer.getId());
        when(transfers.findById(transferId)).thenReturn(Optional.of(salary));
        List<Transaction> credits = List.of(
                tx(TransactionType.TRANSFER_CREDIT, "2500.00", "Salaire novembre", transferId.toString(),
                        "2026-11-28T08:00:00Z"),
                tx(TransactionType.DEPOSIT, "100.00", "Depot especes", null, "2026-11-02T23:30:00Z"));
        when(transactions.findByAccountIdInAndTransactionTypeInAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                eq(List.of(aliceAccount.getId())),
                eq(List.of(TransactionType.DEPOSIT, TransactionType.TRANSFER_CREDIT)),
                eq(Instant.parse("2026-09-03T00:00:00Z")), eq(PageRequest.of(0, InflowService.MAX_ITEMS))))
                .thenReturn(credits);

        List<InflowItem> items = service.inflows(ALICE, LocalDate.parse("2026-09-03"));

        assertThat(items).hasSize(2);
        assertThat(items.get(0).counterpartyName()).isEqualTo("FR7610107001011234567890129");
        assertThat(items.get(0).label()).isEqualTo("Salaire novembre");
        assertThat(items.get(0).executionDate()).isEqualTo(LocalDate.parse("2026-11-28"));
        assertThat(items.get(0).type()).isEqualTo("CREDIT");
        assertThat(items.get(1).counterpartyName()).isEqualTo("Depot especes");
        assertThat(items.get(1).executionDate()).isEqualTo(LocalDate.parse("2026-11-02"));   // date en UTC
    }

    @Test
    void sansCompte_listeVide() {
        when(accounts.findByCustomerId(ALICE)).thenReturn(List.of());
        assertThat(service.inflows(ALICE, LocalDate.parse("2026-09-03"))).isEmpty();
        verify(transactions, never())
                .findByAccountIdInAndTransactionTypeInAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(any(), any(), any(), any());
    }

    @Test
    void dateHorsLimites_400() {
        assertThatThrownBy(() -> service.inflows(ALICE, LocalDate.parse("2026-12-03")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.inflows(ALICE, LocalDate.parse("2024-01-01")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
