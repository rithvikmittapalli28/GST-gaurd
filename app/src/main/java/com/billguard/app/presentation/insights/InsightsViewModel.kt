package com.billguard.app.presentation.insights

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.repo.BillRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CategorySpend(
    val category: ExpenseCategory,
    val totalSpend: Double,
    val totalGst: Double
)

data class InsightsUiState(
    val totalSpend: Double = 0.0,
    val totalGst: Double = 0.0,
    val categorySpends: List<CategorySpend> = emptyList(),
    val selectedCategory: ExpenseCategory? = null,
    val isLoading: Boolean = true
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val billRepository: BillRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(InsightsUiState())
    val uiState = _uiState.asStateFlow()

    init {
        loadInsights()
    }

    private fun loadInsights() {
        viewModelScope.launch {
            billRepository.getAllBills().collect { bills ->
                val allItems = bills.flatMap { it.items }
                val grouped = allItems.groupBy { it.category }

                val categorySpends = ExpenseCategory.entries.map { cat ->
                    val itemsInCat = grouped[cat] ?: emptyList()
                    val spend = itemsInCat.sumOf { it.lineTotal }
                    val gst = itemsInCat.sumOf { (it.cgst ?: 0.0) + (it.sgst ?: 0.0) + (it.igst ?: 0.0) }
                    CategorySpend(category = cat, totalSpend = spend, totalGst = gst)
                }.filter { it.totalSpend > 0.0 }
                    .sortedByDescending { it.totalSpend }

                val grandSpend = bills.sumOf { it.grandTotal ?: 0.0 }
                val grandGst = bills.sumOf { it.totalTax ?: 0.0 }

                _uiState.update {
                    it.copy(
                        totalSpend = grandSpend,
                        totalGst = grandGst,
                        categorySpends = categorySpends,
                        isLoading = false
                    )
                }
            }
        }
    }

    fun selectCategory(cat: ExpenseCategory?) {
        _uiState.update { it.copy(selectedCategory = cat) }
    }
}
