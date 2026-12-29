package com.billguard.app.presentation.verification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.core.notification.NotificationHelper
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.VerificationResult
import com.billguard.app.domain.model.VerificationStatus
import com.billguard.app.domain.repo.BillRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class VerificationUiState(
    val bill: Bill? = null,
    val result: VerificationResult? = null,
    val isLoading: Boolean = true
)

@HiltViewModel
class VerificationResultViewModel @Inject constructor(
    private val billRepository: BillRepository,
    private val notificationHelper: NotificationHelper
) : ViewModel() {

    private val _uiState = MutableStateFlow(VerificationUiState())
    val uiState = _uiState.asStateFlow()

    fun loadVerificationResult(billId: String) {
        viewModelScope.launch {
            combine(
                billRepository.getBillById(billId),
                billRepository.getVerificationResultByBillId(billId)
            ) { bill, result ->
                Pair(bill, result)
            }.collect { (bill, result) ->
                _uiState.update {
                    it.copy(
                        bill = bill,
                        result = result,
                        isLoading = false
                    )
                }
                bill?.let {
                    val hasIssue = it.overallStatus != VerificationStatus.NO_ISSUES_FOUND
                    notificationHelper.showVerificationCompletedNotification(it.storeName, hasIssue)
                }
            }
        }
    }
}
