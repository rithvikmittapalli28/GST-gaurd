package com.billguard.app.presentation.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.repo.BillRepository
import com.billguard.app.domain.repo.GstinRepository
import com.billguard.app.domain.repo.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val isContributionEnabled: Boolean = false,
    val selectedLanguage: String = "en",
    val exportFilePath: String? = null,
    val geminiApiKey: String = ""
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val billRepository: BillRepository,
    private val gstinRepository: GstinRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                userPreferencesRepository.isDataContributionEnabled,
                userPreferencesRepository.selectedLanguage,
                userPreferencesRepository.geminiApiKey
            ) { contrib, lang, key ->
                SettingsUiState(
                    isContributionEnabled = contrib,
                    selectedLanguage = lang,
                    geminiApiKey = key
                )
            }.collect { state ->
                _uiState.update {
                    it.copy(
                        isContributionEnabled = state.isContributionEnabled,
                        selectedLanguage = state.selectedLanguage,
                        geminiApiKey = state.geminiApiKey
                    )
                }
            }
        }
    }

    fun onGeminiApiKeySaved(key: String) {
        viewModelScope.launch {
            userPreferencesRepository.setGeminiApiKey(key)
        }
    }

    fun onContributionToggled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDataContributionEnabled(enabled)
        }
    }

    fun onLanguageSelected(lang: String) {
        viewModelScope.launch {
            userPreferencesRepository.setSelectedLanguage(lang)
        }
    }

    fun exportToCsv(onSuccess: (File) -> Unit) {
        viewModelScope.launch {
            val bills = billRepository.getAllBills().first()
            val file = File(context.cacheDir, "billguard_export_${System.currentTimeMillis()}.csv")
            file.bufferedWriter().use { writer ->
                writer.write("BillID,StoreName,GSTIN,InvoiceDate,GrandTotal,TotalGST,Category,Status\n")
                bills.forEach { b ->
                    val line = listOf(
                        b.id,
                        b.storeName.orEmpty(),
                        b.gstin.orEmpty(),
                        b.invoiceDate.orEmpty(),
                        b.grandTotal?.toString().orEmpty(),
                        b.totalTax?.toString().orEmpty(),
                        b.primaryCategory.displayName,
                        b.overallStatus.name
                    ).joinToString(",") { "\"$it\"" }
                    writer.write(line + "\n")
                }
            }
            onSuccess(file)
        }
    }

    fun deleteAllData(onComplete: () -> Unit) {
        viewModelScope.launch {
            billRepository.deleteAllBills()
            gstinRepository.clearCache()
            userPreferencesRepository.clearAllOverrides()
            userPreferencesRepository.setDataContributionEnabled(false)
            onComplete()
        }
    }
}
