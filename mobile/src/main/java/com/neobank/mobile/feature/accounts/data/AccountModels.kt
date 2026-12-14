package com.neobank.mobile.feature.accounts.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal

object BigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("BigDecimal", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: BigDecimal) {
        encoder.encodeString(value.toPlainString())
    }
    override fun deserialize(decoder: Decoder): BigDecimal {
        val input = decoder as? JsonDecoder ?: throw kotlinx.serialization.SerializationException("Expected JsonDecoder")
        val element = input.decodeJsonElement()
        return when (element) {
            is JsonPrimitive -> {
                val content = element.content
                if (content.isBlank() || content == "null") BigDecimal.ZERO else BigDecimal(content)
            }
            else -> BigDecimal.ZERO
        }
    }
}

@Serializable
data class AccountDto(
    val id: String,
    val accountNumber: String,
    val customerId: String,
    val accountType: String, // CHECKING / SAVINGS
    @Serializable(with = BigDecimalSerializer::class)
    val balance: BigDecimal,
    val currency: String, // MAD / EUR / USD
    val status: String, // ACTIVE / BLOCKED / CLOSED
    val createdAt: String
)

@Serializable
data class BalanceDto(
    val accountId: String,
    @Serializable(with = BigDecimalSerializer::class)
    val balance: BigDecimal,
    val currency: String
)

@Serializable
data class TransactionDto(
    val id: String,
    val accountId: String,
    val transactionType: String, // DEPOSIT, WITHDRAWAL, TRANSFER_DEBIT, TRANSFER_CREDIT
    @Serializable(with = BigDecimalSerializer::class)
    val amount: BigDecimal,
    val currency: String = "MAD",
    val description: String? = null,
    val transferReference: String? = null,
    val reference: String? = null,
    val createdAt: String
)

@Serializable
data class SpringPageDto<T>(
    val content: List<T>,
    val number: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
    val first: Boolean,
    val last: Boolean
)

@Serializable
data class DashboardDto(
    val accountId: String,
    val balance: BalanceDto? = null,
    val transactions: SpringPageDto<TransactionDto>? = null,
    val notifications: JsonElement? = null,
    val degraded: List<String> = emptyList()
)
