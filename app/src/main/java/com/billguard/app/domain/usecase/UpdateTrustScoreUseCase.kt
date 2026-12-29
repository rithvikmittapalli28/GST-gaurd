package com.billguard.app.domain.usecase

import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.VerificationResult
import com.billguard.app.domain.model.VerificationStatus
import com.billguard.app.domain.repo.TrustScoreRepository
import com.billguard.app.domain.repo.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import javax.inject.Inject

class UpdateTrustScoreUseCase @Inject constructor(
    private val trustScoreRepository: TrustScoreRepository,
    private val userPreferencesRepository: UserPreferencesRepository
) {

    suspend operator fun invoke(bill: Bill, verificationResult: VerificationResult): Result<Unit> {
        val isOptedIn = userPreferencesRepository.isDataContributionEnabled.first()
        if (!isOptedIn) {
            return Result.success(Unit) // Consent not given, do not upload
        }

        val gstin = bill.gstin ?: return Result.success(Unit)

        // Deduplication hash: GSTIN + invoice_number + invoice_date + total
        val dedupeRaw = "${gstin}_${bill.invoiceNumber.orEmpty()}_${bill.invoiceDate.orEmpty()}_${bill.grandTotal ?: 0.0}"
        val invoiceHash = sha256(dedupeRaw)

        val hasRateMismatch = verificationResult.overallStatus == VerificationStatus.POSSIBLE_RATE_MISMATCH
        val hasGstinIssue = !verificationResult.isGstinValid
        val hasCalcInconsistency = !verificationResult.calculationConsistent

        return trustScoreRepository.queueContribution(
            gstin = gstin,
            invoiceHash = invoiceHash,
            hasRateMismatch = hasRateMismatch,
            hasGstinIssue = hasGstinIssue,
            hasCalcInconsistency = hasCalcInconsistency
        )
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
