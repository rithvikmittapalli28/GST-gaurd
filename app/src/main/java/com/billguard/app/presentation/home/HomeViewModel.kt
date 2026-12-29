package com.billguard.app.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.repo.BillRepository
import com.billguard.app.domain.repo.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val bills: List<Bill> = emptyList(),
    val totalMonthlySpend: Double = 0.0,
    val totalMonthlyTax: Double = 0.0,
    val isLoading: Boolean = true,
    val needsOnboarding: Boolean = false
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val billRepository: BillRepository,
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState = _uiState.asStateFlow()

    init {
        checkOnboarding()
        loadBills()
    }

    private fun checkOnboarding() {
        viewModelScope.launch {
            userPreferencesRepository.hasCompletedOnboarding.collect { completed ->
                if (!completed) {
                    _uiState.update { it.copy(needsOnboarding = true) }
                }
            }
        }
    }

    private fun loadBills() {
        viewModelScope.launch {
            billRepository.getAllBills().collect { billList ->
                val totalSpend = billList.sumOf { it.grandTotal ?: 0.0 }
                val totalTax = billList.sumOf { it.totalTax ?: 0.0 }
                _uiState.update {
                    it.copy(
                        bills = billList,
                        totalMonthlySpend = totalSpend,
                        totalMonthlyTax = totalTax,
                        isLoading = false
                    )
                }
            }
        }
    }
}
