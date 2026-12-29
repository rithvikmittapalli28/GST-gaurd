package com.billguard.app.presentation.shop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.model.DisputeReport
import com.billguard.app.domain.model.ShopTrustScore
import com.billguard.app.domain.repo.TrustScoreRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class ShopDetailUiState(
    val trustScore: ShopTrustScore? = null,
    val isLoading: Boolean = true,
    val disputeSubmittedSuccess: Boolean = false,
    val searchQuery: String = ""
)

@HiltViewModel
class ShopDetailViewModel @Inject constructor(
    private val trustScoreRepository: TrustScoreRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ShopDetailUiState())
    val uiState = _uiState.asStateFlow()

    fun loadShopTrust(gstin: String) {
        if (gstin.isBlank()) {
            _uiState.update { it.copy(isLoading = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = trustScoreRepository.getTrustScore(gstin)
            _uiState.update {
                it.copy(
                    trustScore = result.getOrNull(),
                    isLoading = false
                )
            }
        }
    }

    fun submitDispute(gstin: String, reason: String, email: String?) {
        viewModelScope.launch {
            val report = DisputeReport(
                id = UUID.randomUUID().toString(),
                gstin = gstin,
                reason = reason,
                contactEmail = email
            )
            val res = trustScoreRepository.submitDispute(report)
            if (res.isSuccess) {
                _uiState.update { it.copy(disputeSubmittedSuccess = true) }
            }
        }
    }
}
