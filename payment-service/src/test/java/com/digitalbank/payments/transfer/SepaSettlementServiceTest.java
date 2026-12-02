package com.digitalbank.payments.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.digitalbank.payments.corebanking.CoreBankingClient;
import com.digitalbank.payments.corebanking.CoreBankingException;
import com.digitalbank.payments.corebanking.CoreBankingException.Reason;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Règlement SEPA : terminer, ou rembourser le client depuis le compte technique (une seule fois). */
class SepaSettlementServiceTest {

    private static final String REJECTED = "GB29NWBK60161331926819";

    private TransferRepository repository;
    private CoreBankingClient core;
    private SepaSettlementService settlement;
    private final org.springframework.context.ApplicationEventPublisher events =
            mock(org.springframework.context.ApplicationEventPublisher.class);

    @BeforeEach
    void setUp() {
        repository = mock(TransferRepository.class);
        core = mock(CoreBankingClient.class);
        settlement = new SepaSettlementService(repository, core, new SimulatedBank(), events, "NEOBANK-SEPA-OUT");
    }

    private Transfer sepa(String destination, boolean debited) {
        Transfer t = new Transfer(UUID.randomUUID(), "k", "FR7630006000011234567890189", destination,
                new BigDecimal("40.00"), "EUR", TransferStatus.PENDING, null, TransferType.SEPA);
        if (debited) {
            t.markDebited(UUID.randomUUID());
        }
        when(repository.lockById(t.getId())).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void accepte_termineSansMouvement() {
        Transfer t = sepa("DE89370400440532013000", true);
        settlement.settleOne(t.getId());
        assertThat(t.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        verify(core, never()).refundAsService(anyString(), anyString(), any(), anyString(), anyString());
    }

    @Test
    void rejete_rembourseDepuisLeCompteTechniqueAvecUneCleUnique() {
        Transfer t = sepa(REJECTED, true);
        settlement.settleOne(t.getId());
        assertThat(t.getStatus()).isEqualTo(TransferStatus.FAILED);
        verify(core).refundAsService("NEOBANK-SEPA-OUT", "FR7630006000011234567890189", new BigDecimal("40.00"),
                "Refund SEPA payment " + t.getId(), "refund-" + t.getId());
    }

    @Test
    void remboursementImpossible_ordreResteEnAttentePourLeProchainPassage() {
        Transfer t = sepa(REJECTED, true);
        when(core.refundAsService(anyString(), anyString(), any(), anyString(), anyString()))
                .thenThrow(new CoreBankingException(Reason.UNAVAILABLE, "down", null));
        assertThatThrownBy(() -> settlement.settleOne(t.getId())).isInstanceOf(CoreBankingException.class);
        assertThat(t.getStatus()).isEqualTo(TransferStatus.PENDING);
    }

    @Test
    void debitNonConfirme_rienARegler() {
        Transfer t = sepa(REJECTED, false);
        settlement.settleOne(t.getId());
        assertThat(t.getStatus()).isEqualTo(TransferStatus.PENDING);
        verify(core, never()).refundAsService(anyString(), anyString(), any(), anyString(), anyString());
    }

    @Test
    void reglementTermine_evenementApresLeCommit_echecDeRemboursement_aucun() {
        Transfer ok = sepa("DE89370400440532013000", true);
        settlement.settleOne(ok.getId());
        var captor = org.mockito.ArgumentCaptor.forClass(com.digitalbank.payments.events.PaymentFinished.class);
        verify(events).publishEvent(captor.capture());
        assertThat(captor.getValue().status()).isEqualTo(TransferStatus.COMPLETED);

        Transfer ko = sepa(REJECTED, true);
        when(core.refundAsService(anyString(), anyString(), any(), anyString(), anyString()))
                .thenThrow(new CoreBankingException(Reason.UNAVAILABLE, "down", null));
        assertThatThrownBy(() -> settlement.settleOne(ko.getId())).isInstanceOf(CoreBankingException.class);
        verify(events, org.mockito.Mockito.times(1)).publishEvent(any(Object.class));   // toujours un seul : celui du premier
    }
}
