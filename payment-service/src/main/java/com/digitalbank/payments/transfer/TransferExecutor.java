package com.digitalbank.payments.transfer;

import com.digitalbank.payments.corebanking.CoreBankingClient;
import com.digitalbank.payments.corebanking.CoreBankingClient.CoreTransfer;
import com.digitalbank.payments.corebanking.CoreBankingException;
import com.digitalbank.payments.events.PaymentFinished;
import com.digitalbank.payments.security.Caller;
import com.digitalbank.payments.transfer.TransferDtos.Response;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Déplace l'argent d'un ordre de paiement dans Core Banking, seule source de vérité des soldes (CONTRAT.md §4.7).
 *
 * <p>Pas de transaction de base de données autour de l'appel HTTP : l'ordre est d'abord enregistré PENDING, puis
 * Core Banking est appelé avec la clé d'idempotence {@code payment-<id de l'ordre>}, propre à cet ordre :
 * <ul>
 *   <li>succès : l'ordre garde l'id du virement Core Banking ; interne et instantané passent à COMPLETED,
 *       SEPA reste PENDING jusqu'au règlement interbancaire ({@link SepaSettlementService}) ;</li>
 *   <li>refus définitif (404, 409, 400...) : rien n'a bougé, l'ordre est supprimé et l'erreur renvoyée,
 *       comme avant l'étape 6 (le client peut réessayer avec la même clé) ;</li>
 *   <li>Core Banking indisponible : on ne sait pas si l'argent a bougé. L'ordre reste PENDING et 503 est renvoyé ;
 *       le client renvoie la même requête, et {@link #resume} rappelle Core Banking avec la même clé :
 *       Core Banking renvoie alors le virement déjà fait au lieu d'en faire un second.</li>
 * </ul>
 */
@Component
public class TransferExecutor {

    private final TransferRepository transfers;
    private final CoreBankingClient coreBanking;
    private final String sepaOutgoingAccount;
    private final ApplicationEventPublisher events;

    public TransferExecutor(TransferRepository transfers, CoreBankingClient coreBanking, ApplicationEventPublisher events,
                            @Value("${core-banking.sepa-outgoing-account}") String sepaOutgoingAccount) {
        this.transfers = transfers;
        this.coreBanking = coreBanking;
        this.sepaOutgoingAccount = sepaOutgoingAccount;
        this.events = events;
    }

    public static String validKey(String key) {
        if (key == null || key.isBlank() || key.length() > 64) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key");
        }
        return key;
    }

    /** Ordre déjà reçu avec cette clé : on le renvoie, en reprenant son débit s'il n'a pas été confirmé. */
    public Optional<Response> resume(Caller caller, String key) {
        return transfers.findByCustomerIdAndIdempotencyKey(caller.userId(), key)
                .map(existing -> existing.awaitingDebit() ? execute(existing, caller) : existing)
                .map(Response::from);
    }

    /** Enregistre l'ordre PENDING puis déplace l'argent. */
    public Response submit(Transfer order, Caller caller) {
        Transfer saved;
        try {
            saved = transfers.saveAndFlush(order);
        } catch (DataIntegrityViolationException sameKeyAtTheSameTime) {
            // Deux requêtes simultanées avec la même clé : la première l'emporte
            return resume(caller, order.getIdempotencyKey()).orElseThrow(() -> sameKeyAtTheSameTime);
        }
        return Response.from(execute(saved, caller));
    }

    /** Enregistre un ordre déjà terminé sans mouvement d'argent (ex. instantané rejeté par la banque destinataire). */
    public Response record(Transfer order) {
        Transfer saved = transfers.save(order);
        finished(saved);
        return Response.from(saved);
    }

    Transfer execute(Transfer order, Caller caller) {
        String destination = order.getType() == TransferType.INTERNAL ? order.getDestinationIban() : sepaOutgoingAccount;
        CoreTransfer done = call(order, () -> coreBanking.transferAsUser(order.getSourceIban(), destination,
                order.getAmount(), description(order), coreKey(order.getId()), caller.token()));
        order.markDebited(done.id());
        if (order.getType() != TransferType.SEPA) {
            order.markCompleted();
        }
        Transfer saved = transfers.save(order);
        finished(saved);
        return saved;
    }


    /** Ordre terminé : payment.completed ou payment.failed vers Notification (étape 7). SEPA en attente : rien. */
    void finished(Transfer order) {
        if (order.getStatus() != TransferStatus.PENDING) {
            events.publishEvent(new PaymentFinished(order.getId(), order.getCustomerId(), order.getStatus(),
                    order.getFailureReason()));
        }
    }

    private <T> T call(Transfer order, Supplier<T> request) {
        try {
            return request.get();
        } catch (CoreBankingException e) {
            if (!e.outcomeUnknown()) {
                transfers.delete(order);   // refus définitif : rien n'a bougé
            }
            throw e.toResponse();
        }
    }

    static String coreKey(UUID orderId) {
        return "payment-" + orderId;
    }

    /** Libellé visible dans l'historique Core Banking. Toujours identique pour un ordre (fait partie de l'idempotence). */
    static String description(Transfer order) {
        String base = "Payment " + order.getType() + " " + order.getId();
        return order.getReference() == null || order.getReference().isBlank()
                ? base : order.getReference() + " (" + base + ")";
    }
}
