package com.billguard.app.domain.usecase

import com.billguard.app.domain.model.ShopTrustScore
import com.billguard.app.domain.repo.TrustScoreRepository
import javax.inject.Inject

class GetShopTrustScoreUseCase @Inject constructor(
    private val trustScoreRepository: TrustScoreRepository
) {
    suspend operator fun invoke(gstin: String): Result<ShopTrustScore> {
        return trustScoreRepository.getTrustScore(gstin)
    }
}
