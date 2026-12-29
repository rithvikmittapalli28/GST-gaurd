package com.billguard.app.presentation.scan

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.usecase.ExtractBillDataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ScanUiState(
    val isScanning: Boolean = false,
    val progressMessage: String = "",
    val extractedBill: Bill? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val extractBillDataUseCase: ExtractBillDataUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScanUiState())
    val uiState = _uiState.asStateFlow()

    fun onImageScanned(uri: Uri, onComplete: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, progressMessage = "Running on-device OCR...") }
            val result = extractBillDataUseCase(uri)
            if (result.isSuccess) {
                CurrentScannedBillHolder.currentBill = result.getOrNull()
                _uiState.update { it.copy(isScanning = false, extractedBill = result.getOrNull()) }
                onComplete()
            } else {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        errorMessage = result.exceptionOrNull()?.message ?: "Extraction failed"
                    )
                }
            }
        }
    }
}

object CurrentScannedBillHolder {
    var currentBill: Bill? = null
}
