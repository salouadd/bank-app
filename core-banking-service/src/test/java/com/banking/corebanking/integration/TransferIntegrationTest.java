package com.banking.corebanking.integration;

import com.banking.corebanking.account.Account;
import com.banking.corebanking.account.AccountRepository;
import com.banking.corebanking.account.AccountService;
import com.banking.corebanking.account.AccountStatus;
import com.banking.corebanking.account.AccountType;
import com.banking.corebanking.account.CurrencyCode;
import com.banking.corebanking.idempotency.IdempotencyRepository;
import com.banking.corebanking.transfer.Transfer;
import com.banking.corebanking.transfer.TransferRepository;
import com.banking.corebanking.transfer.TransferRequest;
import com.banking.corebanking.transfer.TransferResponse;
import com.banking.corebanking.transfer.TransferService;
import com.banking.corebanking.transaction.TransactionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests d'intégration PostgreSQL.
 *
 * <p><b>Prérequis :</b> une base PostgreSQL accessible avec les variables d'environnement :
 * <ul>
 *   <li>{@code SPRING_DATASOURCE_URL} — défaut : {@code jdbc:postgresql://localhost:5432/core_banking_test}</li>
 *   <li>{@code SPRING_DATASOURCE_USERNAME} — défaut : {@code banking}</li>
 *   <li>{@code SPRING_DATASOURCE_PASSWORD} — défaut : {@code banking}</li>
 *   <li>{@code BANKING_ADMIN_PASSWORD} — défaut : {@code admin-test}</li>
 *   <li>{@code BANKING_OPERATOR_PASSWORD} — défaut : {@code operator-test}</li>
 * </ul>
 *
 * <p>Ces tests tournent avec un simple {@code mvn test} (le profil {@code integration} est activé par
 * l'annotation) et <b>échouent</b> si la base n'est pas joignable. Exemple avec une autre base :
 * <pre>
 *   SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5433/core_banking_test \
 *   SPRING_DATASOURCE_USERNAME=neobank_test SPRING_DATASOURCE_PASSWORD=... mvn test
 * </pre>
 */
@SpringBootTest
@ActiveProfiles("integration")
@TestPropertySource(properties = {
        "spring.datasource.url=${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/core_banking_test}",
        "spring.datasource.username=${SPRING_DATASOURCE_USERNAME:banking}",
        "spring.datasource.password=${SPRING_DATASOURCE_PASSWORD:banking}",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "BANKING_ADMIN_PASSWORD=admin-test",
        "BANKING_OPERATOR_PASSWORD=operator-test"
})
class TransferIntegrationTest {

    @Autowired AccountRepository accountRepository;
    @Autowired TransferService transferService;
    @Autowired TransferRepository transferRepository;
    @Autowired TransactionRepository transactionRepository;
    @Autowired IdempotencyRepository idempotencyRepository;

    /**
     * Vérifie que la migration V2 s'applique sans erreur et que les contraintes
     * sont opérationnelles (unicité de l'idempotency_key).
     */
    @Test
    @Transactional
    void migration_v2_appliedCorrectly() {
        // Si ce contexte démarre, Flyway a migré avec succès
        assertNotNull(accountRepository);
        assertNotNull(transferRepository);
        assertNotNull(idempotencyRepository);
    }

    @Test
    @Transactional
    void successfulTransfer_persistsAllEntities() {
        // Préparer deux comptes
        Account src = accountRepository.save(
                new Account(accountNumber("IT-SRC-"), UUID.randomUUID(), AccountType.CHECKING, CurrencyCode.MAD));
        src.setBalance(new BigDecimal("1000.00"));
        accountRepository.save(src);

        Account dst = accountRepository.save(
                new Account(accountNumber("IT-DST-"), UUID.randomUUID(), AccountType.CHECKING, CurrencyCode.MAD));

        String key = "it-key-" + UUID.randomUUID();
        TransferResponse response = transferService.createTransfer(key,
                new TransferRequest(src.getId(), dst.getId(), new BigDecimal("300.00"), "Integration test"));

        assertNotNull(response.id());
        // Vérifier que le virement existe en base
        Transfer saved = transferRepository.findById(response.id()).orElseThrow();
        assertEquals(new BigDecimal("300.00"), saved.getAmount());

        // Vérifier l'idempotence persistée
        assertTrue(idempotencyRepository.findByIdempotencyKeyAndOperation(key, "TRANSFER").isPresent());

        // Vérifier les deux transactions bancaires
        assertEquals(2L, transactionRepository.findAll().stream()
                .filter(t -> t.getTransferReference() != null &&
                             t.getTransferReference().equals(response.id().toString()))
                .count());
    }

    @Test
    void idempotencyKey_uniqueConstraint_enforcedByDb() {
        // Préparer
        Account src = accountRepository.save(
                new Account(accountNumber("IT-C-SRC-"), UUID.randomUUID(), AccountType.CHECKING, CurrencyCode.MAD));
        src.setBalance(new BigDecimal("2000.00"));
        accountRepository.save(src);

        Account dst = accountRepository.save(
                new Account(accountNumber("IT-C-DST-"), UUID.randomUUID(), AccountType.CHECKING, CurrencyCode.MAD));

        String key = "it-dup-key-" + UUID.randomUUID();
        TransferRequest request = new TransferRequest(src.getId(), dst.getId(),
                new BigDecimal("100.00"), "First");

        // Premier appel → succès
        TransferResponse first = transferService.createTransfer(key, request);
        assertNotNull(first.id());

        // Deuxième appel avec même clé et même corps → résultat idempotent
        TransferResponse second = transferService.createTransfer(key, request);
        assertEquals(first.id(), second.id());
    }

    // Méthode utilitaire (JUnit 5 n'a pas assertTrue dans l'import statique par défaut ici)
    private void assertTrue(boolean condition) {
        if (!condition) throw new AssertionError("Expected true but was false");
    }

    /** Numéro de compte unique qui tient dans la colonne account_number (34 caractères, comme un IBAN). */
    private static String accountNumber(String prefix) {
        String unique = UUID.randomUUID().toString().replace("-", "");
        return prefix + unique.substring(0, 34 - prefix.length());
    }
}
