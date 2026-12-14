package com.neobank.mobile.feature.payments.ui

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

fun isValidIban(iban: String): Boolean {
    val cleaned = iban.replace("\\s".toRegex(), "").uppercase()
    val ibanRegex = "^[A-Z]{2}\\d{2}[A-Za-z0-9]{1,30}$".toRegex()
    return cleaned.matches(ibanRegex)
}

fun mapPaymentError(code: String?, message: String?): String {
    return when (code) {
        "INSUFFICIENT_FUNDS" -> "Fonds insuffisants sur le compte source pour effectuer ce virement."
        "ACCOUNT_NOT_ACTIVE" -> "Le compte source ou le destinataire n'est pas actif."
        "CURRENCY_MISMATCH" -> "Incompatibilité de devises entre les comptes."
        "BUSINESS_RULE" -> "Règle métier non respectée (montant max dépassé: SEPA ≤ 10 000 €, Instantané ≤ 5 000 €)."
        "IDEMPOTENCY_CONFLICT" -> "Conflit d'idempotence : ce virement a déjà été soumis."
        else -> message ?: "Une erreur est survenue lors du virement."
    }
}

fun formatAmount(amount: BigDecimal, currency: String = "MAD"): String {
    val format = NumberFormat.getCurrencyInstance(Locale.FRANCE).apply {
        maximumFractionDigits = 2
    }
    return "${format.format(amount)} $currency"
}
