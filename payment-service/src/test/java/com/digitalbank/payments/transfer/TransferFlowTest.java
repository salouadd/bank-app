package com.digitalbank.payments.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.digitalbank.payments.beneficiary.Beneficiary;
import com.digitalbank.payments.beneficiary.BeneficiaryRepository;
import com.digitalbank.payments.corebanking.CoreBankingClient;
import com.digitalbank.payments.corebanking.CoreBankingClient.CoreAccount;
import com.digitalbank.payments.corebanking.CoreBankingClient.CoreTransfer;
import com.digitalbank.payments.corebanking.CoreBankingException;
import com.digitalbank.payments.corebanking.CoreBankingException.Reason;
import com.digitalbank.payments.security.Caller;
import com.digitalbank.payments.transfer.TransferDtos.Request;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** Les ordres de paiement passent par Core Banking, seule source de vérité des soldes (étape 6). */
class TransferFlowTest {

    private static final String ALICE_IBAN = "FR7630006000011234567890189";
    private static final String BOB_IBAN = "DE89370400440532013000";
    private static final String SEPA_OUT = "NEOBANK-SEPA-OUT";

    private final Caller alice = new Caller(UUID.randomUUID(), "alice-jwt");

    private TransferRepository repository;
    private CoreBankingClient core;
    private TransferService internal;
    private SepaTransferService sepa;
    private InstantTransferService instant;
    private BeneficiaryRepository beneficiaries;
    private SimulatedBank bank;
    private org.springframework.context.ApplicationEventPublisher events;

    @BeforeEach
    void setUp() {
        repository = mock(TransferRepository.class);
        core = mock(CoreBankingClient.class);
        beneficiaries = mock(BeneficiaryRepository.class);
        bank = mock(SimulatedBank.class);
        events = mock(org.springframework.context.ApplicationEventPublisher.class);
        when(repository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(repository.findByCustomerIdAndIdempotencyKey(any(), anyString())).thenReturn(Optional.empty());
        when(core.findAccount(ALICE_IBAN, "alice-jwt"))
                .thenReturn(new CoreAccount(UUID.randomUUID(), ALICE_IBAN, alice.userId(), "EUR", "ACTIVE"));

        TransferExecutor executor = new TransferExecutor(repository, core, events, SEPA_OUT);
        internal = new TransferService(core, executor);
        sepa = new SepaTransferService(internal, executor, beneficiaries);
        instant = new InstantTransferService(sepa, executor, bank);
    }

    private static Request request() {
        return new Request(ALICE_IBAN, BOB_IBAN, new BigDecimal("25.00"), "loyer");
    }

    private void coreAccepte() {
        when(core.transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString()))
                .thenReturn(new CoreTransfer(UUID.randomUUID(), "COMPLETED"));
    }

    @Test
    void virementInterne_CoreBankingDeplaceLArgentAvecLeJwtDeLUtilisateur() {
        coreAccepte();

        var response = internal.transfer(alice, "k1", request());

        assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
        verify(core).transferAsUser(eq(ALICE_IBAN), eq(BOB_IBAN), eq(new BigDecimal("25.00")),
                eq("loyer (Payment INTERNAL " + response.id() + ")"), eq("payment-" + response.id()), eq("alice-jwt"));
    }

    @Test
    void fondsInsuffisants_409_etAucunOrdreConserve() {
        when(core.transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString()))
                .thenThrow(new CoreBankingException(Reason.INSUFFICIENT_FUNDS, "409", null));

        assertThatThrownBy(() -> internal.transfer(alice, "k2", request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        verify(repository).delete(any(Transfer.class));
    }

    @Test
    void compteSourceDUnAutre_404_sansOrdreNiMouvement() {
        when(core.findAccount(ALICE_IBAN, "alice-jwt")).thenThrow(new CoreBankingException(Reason.NOT_FOUND, "404", null));

        assertThatThrownBy(() -> internal.transfer(alice, "k3", request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(404));
        verify(repository, never()).saveAndFlush(any());
        verify(core, never()).transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString());
    }

    /** Un ADMIN lit tous les comptes dans Core Banking : Core Banking lui renvoie le compte d'un client. */
    private Caller adminLisantLeCompteDAlice() {
        Caller admin = new Caller(UUID.randomUUID(), "admin-jwt");
        when(core.findAccount(ALICE_IBAN, "admin-jwt"))
                .thenReturn(new CoreAccount(UUID.randomUUID(), ALICE_IBAN, alice.userId(), "EUR", "ACTIVE"));
        coreAccepte();
        return admin;
    }

    private void aucunOrdreNiMouvement() {
        verify(repository, never()).saveAndFlush(any());
        verify(core, never()).transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString());
    }

    private static void est404(Throwable e) {
        assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class,
                r -> assertThat(r.getStatusCode().value()).isEqualTo(404));
    }

    @Test
    void admin_virementInterneDepuisLeCompteDUnClient_404_sansOrdreNiMouvement() {
        Caller admin = adminLisantLeCompteDAlice();

        assertThatThrownBy(() -> internal.transfer(admin, "k-admin-1", request())).satisfies(TransferFlowTest::est404);
        aucunOrdreNiMouvement();
    }

    @Test
    void admin_sepaDepuisLeCompteDUnClient_404_sansOrdreNiMouvement() {
        Caller admin = adminLisantLeCompteDAlice();
        UUID beneficiaireDeLAdmin = beneficiaireDe(admin);

        assertThatThrownBy(() -> sepa.send(admin, "k-admin-2",
                new SepaRequest(ALICE_IBAN, beneficiaireDeLAdmin, BigDecimal.TEN, null)))
                .satisfies(TransferFlowTest::est404);
        aucunOrdreNiMouvement();
    }

    @Test
    void admin_instantaneDepuisLeCompteDUnClient_404_sansOrdreNiMouvement() {
        Caller admin = adminLisantLeCompteDAlice();
        UUID beneficiaireDeLAdmin = beneficiaireDe(admin);

        assertThatThrownBy(() -> instant.send(admin, "k-admin-3",
                new SepaRequest(ALICE_IBAN, beneficiaireDeLAdmin, BigDecimal.TEN, null)))
                .satisfies(TransferFlowTest::est404);
        aucunOrdreNiMouvement();
    }

    @Test
    void coreBankingIndisponible_503_puisRepriseAvecLaMemeCle() {
        when(core.transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString()))
                .thenThrow(new CoreBankingException(Reason.UNAVAILABLE, "timeout", null))
                .thenReturn(new CoreTransfer(UUID.randomUUID(), "COMPLETED"));

        assertThatThrownBy(() -> internal.transfer(alice, "k4", request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
        verify(repository, never()).delete(any(Transfer.class));   // l'argent a peut-être bougé : on garde l'ordre

        // Le client renvoie la même requête : l'ordre PENDING est repris avec la même clé Core Banking
        var pending = org.mockito.ArgumentCaptor.forClass(Transfer.class);
        verify(repository).saveAndFlush(pending.capture());
        when(repository.findByCustomerIdAndIdempotencyKey(alice.userId(), "k4")).thenReturn(Optional.of(pending.getValue()));

        var response = internal.transfer(alice, "k4", request());

        assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
        verify(core, times(2)).transferAsUser(anyString(), anyString(), any(), anyString(),
                eq("payment-" + pending.getValue().getId()), anyString());
    }

    @Test
    void rejeuDUnOrdreTermine_neRappellePasCoreBanking() {
        coreAccepte();
        Transfer done = new Transfer(alice.userId(), "k5", ALICE_IBAN, BOB_IBAN, BigDecimal.ONE, "EUR",
                TransferStatus.PENDING, null, TransferType.INTERNAL);
        done.markDebited(UUID.randomUUID());
        done.markCompleted();
        when(repository.findByCustomerIdAndIdempotencyKey(alice.userId(), "k5")).thenReturn(Optional.of(done));

        assertThat(internal.transfer(alice, "k5", request()).id()).isEqualTo(done.getId());
        verify(core, never()).transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString());
    }

    private UUID beneficiaire() {
        return beneficiaireDe(alice);
    }

    private UUID beneficiaireDe(Caller owner) {
        Beneficiary b = mock(Beneficiary.class);
        when(b.getCustomerId()).thenReturn(owner.userId());
        when(b.getIban()).thenReturn(BOB_IBAN);
        UUID id = UUID.randomUUID();
        when(beneficiaries.findById(id)).thenReturn(Optional.of(b));
        return id;
    }

    @Test
    void sepa_argentVersLeCompteTechnique_ordreResteEnAttenteDuReglement() {
        coreAccepte();

        var response = sepa.send(alice, "k6", new SepaRequest(ALICE_IBAN, beneficiaire(), new BigDecimal("100.00"), null));

        assertThat(response.status()).isEqualTo(TransferStatus.PENDING);
        verify(core).transferAsUser(eq(ALICE_IBAN), eq(SEPA_OUT), eq(new BigDecimal("100.00")), anyString(),
                eq("payment-" + response.id()), eq("alice-jwt"));
    }

    @Test
    void instantaneRejeteParLaBanque_aucunMouvement() {
        when(bank.isRejected(BOB_IBAN)).thenReturn(true);

        var response = instant.send(alice, "k7", new SepaRequest(ALICE_IBAN, beneficiaire(), BigDecimal.TEN, null));

        assertThat(response.status()).isEqualTo(TransferStatus.FAILED);
        verify(core, never()).transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void instantaneAccepte_termine() {
        coreAccepte();

        var response = instant.send(alice, "k8", new SepaRequest(ALICE_IBAN, beneficiaire(), BigDecimal.TEN, null));

        assertThat(response.status()).isEqualTo(TransferStatus.COMPLETED);
        verify(core).transferAsUser(eq(ALICE_IBAN), eq(SEPA_OUT), any(), anyString(), anyString(), eq("alice-jwt"));
    }

    // ------------------------------------------------------------------ étape 7 : événements pour Notification

    private com.digitalbank.payments.events.PaymentFinished event() {
        var captor = org.mockito.ArgumentCaptor.forClass(com.digitalbank.payments.events.PaymentFinished.class);
        verify(events).publishEvent(captor.capture());
        return captor.getValue();
    }

    @Test
    void virementTermine_evenementCompletedPourLUtilisateur() {
        coreAccepte();
        var response = internal.transfer(alice, "e1", request());
        var e = event();
        assertThat(e.paymentId()).isEqualTo(response.id());
        assertThat(e.userId()).isEqualTo(alice.userId());
        assertThat(e.status()).isEqualTo(TransferStatus.COMPLETED);
    }

    @Test
    void instantaneRejete_evenementFailed() {
        when(bank.isRejected(BOB_IBAN)).thenReturn(true);
        instant.send(alice, "e2", new SepaRequest(ALICE_IBAN, beneficiaire(), BigDecimal.TEN, null));
        assertThat(event().reason()).isEqualTo("REJECTED_BY_BANK");
    }

    @Test
    void sepaEnAttenteOuVirementRefuse_aucunEvenement() {
        coreAccepte();
        sepa.send(alice, "e3", new SepaRequest(ALICE_IBAN, beneficiaire(), BigDecimal.TEN, null));
        when(core.transferAsUser(anyString(), anyString(), any(), anyString(), anyString(), anyString()))
                .thenThrow(new CoreBankingException(Reason.INSUFFICIENT_FUNDS, "409", null));
        assertThatThrownBy(() -> internal.transfer(alice, "e4", request())).isInstanceOf(ResponseStatusException.class);
        verify(events, never()).publishEvent(any(Object.class));
    }
}
