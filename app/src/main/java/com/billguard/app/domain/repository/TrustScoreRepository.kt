package com.billguard.app.domain.repo

import com.billguard.app.domain.model.ShopTrustScore
import com.billguard.app.domain.model.DisputeReport

interface TrustScoreRepository {
    suspend fun getTrustScore(gstin: String): Result<ShopTrustScore>
    suspend fun queueContribution(
        gstin: String,
        invoiceHash: String,
        hasRateMismatch: Boolean,
        hasGstinIssue: Boolean,
        hasCalcInconsistency: Boolean
    ): Result<Unit>
    suspend fun submitDispute(report: DisputeReport): Result<Unit>
}
