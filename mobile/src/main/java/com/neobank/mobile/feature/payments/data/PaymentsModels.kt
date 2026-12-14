package com.neobank.mobile.feature.payments.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import java.math.BigDecimal

object PaymentsBigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("PaymentsBigDecimal", PrimitiveKind.STRING)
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
data class BeneficiaryDto(
    val id: String,
    val name: String,
    val iban: String,
    val bic: String? = null
)

@Serializable
data class CreateBeneficiaryRequest(
    val name: String,
    val iban: String,
    val bic: String? = null
)

@Serializable
data class InternalTransferRequest(
    val sourceIban: String,
    val destinationIban: String,
    @Serializable(with = PaymentsBigDecimalSerializer::class)
    val amount: BigDecimal,
    val reference: String? = null
)

@Serializable
data class BeneficiaryTransferRequest(
    val sourceIban: String,
    val beneficiaryId: String,
    @Serializable(with = PaymentsBigDecimalSerializer::class)
    val amount: BigDecimal,
    val reference: String? = null
)

@Serializable
data class TransferDto(
    val id: String,
    val status: String, // PENDING, COMPLETED, FAILED
    val type: String,   // INTERNAL, SEPA, INSTANT
    val sourceIban: String,
    val destinationIban: String? = null,
    @Serializable(with = PaymentsBigDecimalSerializer::class)
    val amount: BigDecimal,
    val currency: String = "MAD",
    val reference: String? = null,
    val failureReason: String? = null,
    val createdAt: String
)
