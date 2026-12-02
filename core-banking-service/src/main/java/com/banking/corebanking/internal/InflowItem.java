package com.banking.corebanking.internal;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Entrée d'argent, au format attendu par financial-coach-service ({@code TransactionFeedItem}, CONTRAT.md §5).
 *
 * @param counterpartyName qui a envoyé l'argent : numéro de compte (IBAN) source pour un virement, libellé pour un
 *                         dépôt. Sert au Coach à regrouper les versements récurrents (salaire).
 * @param type             toujours {@code CREDIT} ici
 */
public record InflowItem(
        String transactionId,
        BigDecimal amount,
        String counterpartyName,
        String label,
        LocalDate executionDate,
        String type
) {
}
