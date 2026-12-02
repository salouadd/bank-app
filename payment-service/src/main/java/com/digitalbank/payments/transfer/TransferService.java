package com.digitalbank.payments.transfer;

import com.digitalbank.payments.beneficiary.IbanValidator;
import com.digitalbank.payments.corebanking.CoreBankingClient;
import com.digitalbank.payments.corebanking.CoreBankingClient.CoreAccount;
import com.digitalbank.payments.corebanking.CoreBankingException;
import com.digitalbank.payments.security.Caller;
import com.digitalbank.payments.transfer.TransferDtos.Request;
import com.digitalbank.payments.transfer.TransferDtos.Response;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Virement interne (entre deux comptes de la banque). Avant l'étape 6, Payments débitait sa propre table de soldes ;
 * maintenant Core Banking fait le mouvement (débit + crédit + grand livre) dans une seule transaction.
 */
@Service
public class TransferService {
    private final CoreBankingClient coreBanking;
    private final TransferExecutor executor;

    public TransferService(CoreBankingClient coreBanking, TransferExecutor executor) {
        this.coreBanking = coreBanking;
        this.executor = executor;
    }

    public Response transfer(Caller caller, String key, Request req) {
        TransferExecutor.validKey(key);

        // Replay of a request we already processed: return the same result, move nothing.
        var existing = executor.resume(caller, key);
        if (existing.isPresent()) {
            return existing.get();
        }

        if (!IbanValidator.isValid(req.sourceIban()) || !IbanValidator.isValid(req.destinationIban())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid IBAN");
        }
        String src = IbanValidator.normalize(req.sourceIban());
        String dst = IbanValidator.normalize(req.destinationIban());
        if (src.equals(dst)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and destination must differ");
        }

        // 404 if the source account doesn't exist or isn't the caller's (Core Banking checks with the user's JWT).
        // Destination, currency and balance are checked by Core Banking in the transfer itself.
        CoreAccount from = account(src, caller);

        return executor.submit(new Transfer(caller.userId(), key, src, dst, req.amount(), from.currency(),
                TransferStatus.PENDING, req.reference(), TransferType.INTERNAL), caller);
    }

    CoreAccount account(String iban, Caller caller) {
        try {
            return coreBanking.findAccount(iban, caller.token());
        } catch (CoreBankingException e) {
            throw e.toResponse();
        }
    }
}
