package com.banking.corebanking.account;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * Comptes techniques de la banque (CONTRAT.md §10.3).
 *
 * <p>Compte « SEPA sortant » : un virement SEPA ou instantané vers une autre banque est un virement Core Banking
 * du compte du client vers ce compte. L'argent ne disparaît donc jamais du grand livre : il attend sur ce compte
 * le règlement interbancaire. Si la banque destinataire rejette le virement, Payments le rembourse depuis ce compte.
 *
 * <p>Le compte est créé au démarrage s'il n'existe pas. Il appartient au client technique {@link #BANK_CUSTOMER_ID},
 * qu'aucun utilisateur d'Identity ne peut avoir : aucun client ne peut le lire ni le débiter.
 */
@Component
public class TechnicalAccounts implements ApplicationRunner {

    /** « Client » propriétaire des comptes techniques. Identity génère des UUID v4 aléatoires, jamais celui-ci. */
    public static final UUID BANK_CUSTOMER_ID = new UUID(0L, 0L);

    private static final Logger log = LoggerFactory.getLogger(TechnicalAccounts.class);

    private final AccountRepository accountRepository;
    private final String sepaOutgoingAccountNumber;

    public TechnicalAccounts(AccountRepository accountRepository,
                             @Value("${banking.technical-accounts.sepa-outgoing}") String sepaOutgoingAccountNumber) {
        this.accountRepository = accountRepository;
        this.sepaOutgoingAccountNumber = AccountService.normalizeAccountNumber(sepaOutgoingAccountNumber);
    }

    @Override
    public void run(ApplicationArguments args) {
        if (sepaOutgoingAccountNumber.isEmpty() || accountRepository.existsByAccountNumber(sepaOutgoingAccountNumber)) {
            return;
        }
        try {
            accountRepository.save(new Account(sepaOutgoingAccountNumber, BANK_CUSTOMER_ID,
                    AccountType.CHECKING, CurrencyCode.EUR));
            log.info("Technical account SEPA outgoing created: {}", sepaOutgoingAccountNumber);
        } catch (DataIntegrityViolationException alreadyCreatedByAnotherInstance) {
            // Deux instances démarrées en même temps : l'autre l'a créé, rien à faire
        }
    }
}
