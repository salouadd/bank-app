package com.digitalbank.payments.transfer;

import com.digitalbank.payments.beneficiary.Beneficiary;
import com.digitalbank.payments.beneficiary.BeneficiaryRepository;
import com.digitalbank.payments.beneficiary.IbanValidator;
import com.digitalbank.payments.corebanking.CoreBankingClient.CoreAccount;
import com.digitalbank.payments.security.Caller;
import com.digitalbank.payments.transfer.TransferDtos.Response;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Virement SEPA vers une autre banque. L'argent passe tout de suite du compte du client au compte technique
 * « SEPA sortant » de Core Banking (CONTRAT.md §10.3) ; l'ordre reste PENDING jusqu'au règlement
 * ({@link SepaSettlementService}), qui le termine ou le rembourse.
 */
@Service
public class SepaTransferService {
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("10000.00");

    private final TransferService accounts;
    private final TransferExecutor executor;
    private final BeneficiaryRepository beneficiaries;

    public SepaTransferService(TransferService accounts, TransferExecutor executor,
                               BeneficiaryRepository beneficiaries) {
        this.accounts = accounts;
        this.executor = executor;
        this.beneficiaries = beneficiaries;
    }

    public Response send(Caller caller, String key, SepaRequest req) {
        TransferExecutor.validKey(key);

        Optional<Response> existing = executor.resume(caller, key);
        if (existing.isPresent()) {
            return existing.get();
        }

        Outgoing out = validateOutgoing(caller, req, MAX_AMOUNT, "Amount exceeds the SEPA limit",
                "SEPA transfers require a EUR account");

        return executor.submit(new Transfer(caller.userId(), key, out.source(), out.destination(),
                req.amount(), "EUR", TransferStatus.PENDING, req.reference(), TransferType.SEPA), caller);
    }

    /** Contrôles communs à SEPA et instantané. */
    Outgoing validateOutgoing(Caller caller, SepaRequest req, BigDecimal maxAmount, String limitMessage,
                              String currencyMessage) {
        if (!IbanValidator.isValid(req.sourceIban())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid IBAN");
        }
        String src = IbanValidator.normalize(req.sourceIban());

        // Same 404 whether the beneficiary doesn't exist or belongs to someone else.
        UUID customerId = caller.userId();
        Beneficiary beneficiary = beneficiaries.findById(req.beneficiaryId())
                .filter(b -> b.getCustomerId().equals(customerId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Beneficiary not found"));
        String dst = beneficiary.getIban();

        if (src.equals(dst)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and destination must differ");
        }
        if (req.amount().compareTo(maxAmount) > 0) {
            throw new ResponseStatusException(HttpStatus.valueOf(422), limitMessage);
        }

        CoreAccount from = accounts.account(src, caller);   // 404 if not the caller's account
        if (!"EUR".equals(from.currency())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, currencyMessage);
        }
        return new Outgoing(src, dst);
    }

    record Outgoing(String source, String destination) {}
}
