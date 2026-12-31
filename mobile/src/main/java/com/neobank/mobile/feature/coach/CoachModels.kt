package com.neobank.mobile.feature.coach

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

object CoachBigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("CoachBigDecimal", PrimitiveKind.STRING)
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
data class BudgetProfileDto(
    val profileId: String,
    val userId: String,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val netMonthlyIncome: BigDecimal,
    val needsRatio: Double,
    val wantsRatio: Double,
    val savingsRatio: Double,
    val version: Int? = null,
    val lastUpdated: String? = null
)

@Serializable
data class UpsertProfileRequest(
    @Serializable(with = CoachBigDecimalSerializer::class)
    val netMonthlyIncome: BigDecimal,
    val needsRatio: Double,
    val wantsRatio: Double,
    val savingsRatio: Double
)

@Serializable
data class AllocationRequest(
    @Serializable(with = CoachBigDecimalSerializer::class)
    val netMonthlyIncome: BigDecimal,
    val customNeedsRatio: Double? = null,
    val customWantsRatio: Double? = null,
    val customSavingsRatio: Double? = null
)

@Serializable
data class AllocationResponse(
    @Serializable(with = CoachBigDecimalSerializer::class)
    val netMonthlyIncome: BigDecimal,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val needsAllocation: BigDecimal,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val wantsAllocation: BigDecimal,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val savingsAllocation: BigDecimal,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val roundingAdjustment: BigDecimal,
    val appliedNeedsRatio: Double,
    val appliedWantsRatio: Double,
    val appliedSavingsRatio: Double
)

@Serializable
data class SalaryProposalDto(
    val salaryDetected: Boolean,
    val detectedSalary: DetectedSalary? = null,
    val suggestedAllocation: AllocationResponse? = null,
    val message: String
)

@Serializable
data class DetectedSalary(
    val employerOrSource: String,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val estimatedSalary: BigDecimal,
    val lastPaymentDate: String,
    val confidenceScore: Double,
    val historicalDates: List<String>
)

@Serializable
data class RecommendationDto(
    val id: String,
    val summary: String,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val potentialMonthlySavings: BigDecimal,
    val detailsPayload: String,
    val createdAt: String
)

@Serializable
data class PageDto<T>(
    val content: List<T>,
    val number: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int
)

@Serializable
data class VaultDto(
    val id: String,
    val vaultName: String,
    val vaultType: String, // FIXED_EXPENSES, SAVINGS, GOAL
    @Serializable(with = CoachBigDecimalSerializer::class)
    val targetAmount: BigDecimal? = null,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val currentBalance: BigDecimal,
    val autoTransferDate: Int? = null,
    val hasCardLinked: Boolean
)

@Serializable
data class CreateVaultRequest(
    val vaultName: String,
    val vaultType: String,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val targetAmount: BigDecimal? = null,
    val autoTransferDate: Int? = null
)

@Serializable
data class RenameVaultRequest(
    val newVaultName: String
)

@Serializable
data class LockIntentRequest(
    @Serializable(with = CoachBigDecimalSerializer::class)
    val amount: BigDecimal
)

@Serializable
data class LockIntentResponse(
    val intentId: String,
    val vaultId: String,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val amount: BigDecimal,
    val scaChallengeMethod: String,
    val expiresAt: String
)

@Serializable
data class LockConfirmRequest(
    val intentId: String,
    val scaCode: String
)

@Serializable
data class LockConfirmResponse(
    val transactionId: String,
    val vaultId: String,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val transferredAmount: BigDecimal
)

@Serializable
data class ConsentStatusDto(
    val consented: Boolean,
    val policyVersion: String,
    val consentedAt: String? = null,
    val revokedAt: String? = null
)

@Serializable
data class UpdateConsentRequest(
    val consented: Boolean,
    val policyVersion: String
)

@Serializable
data class AiBudgetPlanDto(
    val coachSummary: String,
    val verifiedAdvices: List<VerifiedAdvice>,
    val activeSubscriptions: List<String>,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val potentialMonthlySavings: BigDecimal
)

@Serializable
data class VerifiedAdvice(
    val category: String,
    val adviceType: String,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val currentSpending: BigDecimal,
    @Serializable(with = CoachBigDecimalSerializer::class)
    val potentialSavings: BigDecimal,
    val actionableTip: String
)

@Serializable
data class AiAnalysisRequest(
    val categorizedExpenses: Map<String, @Serializable(with = CoachBigDecimalSerializer::class) BigDecimal>,
    val userFinancialGoal: String? = null
)

@Serializable
data class TotpStatusDto(
    val available: Boolean,
    val enabled: Boolean,
    val pending: Boolean
)

/** Renvoyé une seule fois au début de l'enrôlement : ne jamais le journaliser ni le stocker. */
@Serializable
data class TotpEnrollmentDto(
    val secret: String,
    val otpauthUri: String
) {
    // toString() masqué : une data class afficherait sinon ce secret en clair (journal, message d'erreur, rapport de crash)
    override fun toString() = "TotpEnrollmentDto(secret=***, otpauthUri=***)"
}

@Serializable
data class TotpCodeRequest(val code: String) {
    // toString() masqué : une data class afficherait sinon ce secret en clair (journal, message d'erreur, rapport de crash)
    override fun toString() = "TotpCodeRequest(code=***)"
}
