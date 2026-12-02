package com.digitalbank.payments.transfer;

import com.digitalbank.payments.corebanking.CoreBankingClient;
import com.digitalbank.payments.events.PaymentFinished;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Règlement simulé d'un virement SEPA déjà débité (l'argent est sur le compte technique « SEPA sortant ») :
 * accepté → COMPLETED ; rejeté par la banque destinataire → remboursement du client dans Core Banking, puis FAILED.
 */
@Service
public class SepaSettlementService {
    private final TransferRepository transfers;
    private final CoreBankingClient coreBanking;
    private final SimulatedBank bank;
    private final String sepaOutgoingAccount;
    private final ApplicationEventPublisher events;

    public SepaSettlementService(TransferRepository transfers, CoreBankingClient coreBanking, SimulatedBank bank,
                                 ApplicationEventPublisher events,
                                 @Value("${core-banking.sepa-outgoing-account}") String sepaOutgoingAccount) {
        this.transfers = transfers;
        this.coreBanking = coreBanking;
        this.bank = bank;
        this.sepaOutgoingAccount = sepaOutgoingAccount;
        this.events = events;
    }

    // One transaction per transfer, with the row locked: two processes can never settle or refund it twice.
    // If the refund call fails, the transaction rolls back, the transfer stays PENDING and is retried at the next
    // run with the same key "refund-<id>": Core Banking then refunds at most once.
    @Transactional
    public void settleOne(UUID transferId) {
        Transfer t = transfers.lockById(transferId).orElse(null);
        if (t == null || t.getStatus() != TransferStatus.PENDING || t.getCoreBankingTransferId() == null) {
            return; // already handled, or debit not confirmed yet: nothing to settle or refund
        }

        if (bank.isRejected(t.getDestinationIban())) {
            coreBanking.refundAsService(sepaOutgoingAccount, t.getSourceIban(), t.getAmount(),
                    "Refund SEPA payment " + t.getId(), "refund-" + t.getId());
            t.markFailed("REJECTED_BY_BANK");
        } else {
            t.markCompleted();
        }
        // Envoyé sur Kafka seulement si la transaction est validée (étape 7)
        events.publishEvent(new PaymentFinished(t.getId(), t.getCustomerId(), t.getStatus(), t.getFailureReason()));
    }
}
