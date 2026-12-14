package com.neobank.mobile.feature.payments

import com.neobank.mobile.feature.payments.ui.isValidIban
import com.neobank.mobile.feature.payments.ui.mapPaymentError
import org.junit.Assert.*
import org.junit.Test

class PaymentUtilsTest {

    @Test
    fun testIsValidIban() {
        assertTrue(isValidIban("FR76300020001234567890123"))
        assertTrue(isValidIban("ma640111112222333344445555"))
        assertFalse(isValidIban("INVALID"))
        assertFalse(isValidIban("12345"))
    }

    @Test
    fun testMapPaymentError() {
        assertEquals("Fonds insuffisants sur le compte source pour effectuer ce virement.", mapPaymentError("INSUFFICIENT_FUNDS", null))
        assertEquals("Le compte source ou le destinataire n'est pas actif.", mapPaymentError("ACCOUNT_NOT_ACTIVE", null))
        assertEquals("Incompatibilité de devises entre les comptes.", mapPaymentError("CURRENCY_MISMATCH", null))
        assertEquals("Règle métier non respectée (montant max dépassé: SEPA ≤ 10 000 €, Instantané ≤ 5 000 €).", mapPaymentError("BUSINESS_RULE", null))
    }
}
