package com.neobank.mobile.core.ui

import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

fun formatIban(iban: String): String {
    if (iban.isBlank()) return ""
    val clean = iban.uppercase().replace(Regex("\\s+"), "")
    return clean.chunked(4).joinToString(" ")
}

fun formatCurrency(amount: BigDecimal, currency: String): String {
    val formattedNumber = String.format(Locale.FRENCH, "%,.2f", amount)
    return "$formattedNumber $currency"
}

fun formatDateTime(isoString: String): String {
    if (isoString.isBlank()) return ""
    return try {
        // Simple ISO 8601 parser / formatter
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(isoString.substring(0, minOf(isoString.length, 19)))
        if (date != null) {
            val formatter = SimpleDateFormat("dd/MM à HH:mm", Locale.FRENCH)
            formatter.format(date)
        } else {
            isoString
        }
    } catch (e: Exception) {
        isoString
    }
}
