package com.digitalbank.payments.transfer;

import com.digitalbank.payments.security.Caller;
import com.digitalbank.payments.transfer.TransferDtos.Response;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Virement instantané vers une autre banque : la banque destinataire répond tout de suite. Si elle accepte,
 * l'argent passe du compte du client au compte technique « SEPA sortant » et l'ordre est COMPLETED.
 */
@Service
public class InstantTransferService {
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("5000.00");

    private final SepaTransferService outgoing;
    private final TransferExecutor executor;
    private final SimulatedBank bank;

    public InstantTransferService(SepaTransferService outgoing, TransferExecutor executor, SimulatedBank bank) {
        this.outgoing = outgoing;
        this.executor = executor;
        this.bank = bank;
    }

    public Response send(Caller caller, String key, SepaRequest req) {
        TransferExecutor.validKey(key);

        Optional<Response> existing = executor.resume(caller, key);
        if (existing.isPresent()) {
            return existing.get();
        }

        var out = outgoing.validateOutgoing(caller, req, MAX_AMOUNT, "Amount exceeds the instant payment limit",
                "Instant payments require a EUR account");

        // Ask the receiving bank BEFORE moving any money.
        if (bank.isRejected(out.destination())) {
            Transfer failed = new Transfer(caller.userId(), key, out.source(), out.destination(), req.amount(), "EUR",
                    TransferStatus.PENDING, req.reference(), TransferType.INSTANT);
            failed.markFailed("REJECTED_BY_BANK");
            return executor.record(failed);
        }

        return executor.submit(new Transfer(caller.userId(), key, out.source(), out.destination(), req.amount(), "EUR",
                TransferStatus.PENDING, req.reference(), TransferType.INSTANT), caller);
    }
}
