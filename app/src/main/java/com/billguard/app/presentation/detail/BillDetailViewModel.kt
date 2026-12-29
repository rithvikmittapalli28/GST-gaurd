package com.billguard.app.presentation.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.repo.BillRepository
import com.billguard.app.domain.repo.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BillDetailUiState(
    val bill: Bill? = null,
    val isLoading: Boolean = true
)

@HiltViewModel
class BillDetailViewModel @Inject constructor(
    private val billRepository: BillRepository,
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BillDetailUiState())
    val uiState = _uiState.asStateFlow()

    fun loadBill(billId: String) {
        viewModelScope.launch {
            billRepository.getBillById(billId).collect { bill ->
                _uiState.update { it.copy(bill = bill, isLoading = false) }
            }
        }
    }

    fun updatePrimaryCategory(newCategory: ExpenseCategory) {
        val current = _uiState.value.bill ?: return
        viewModelScope.launch {
            val updated = current.copy(primaryCategory = newCategory)
            billRepository.saveBill(updated)
            // Save user override for store
            current.storeName?.let {
                userPreferencesRepository.saveCategoryOverride(it, newCategory.displayName)
            }
        }
    }

    fun updateItemCategory(itemId: String, newCategory: ExpenseCategory) {
        val current = _uiState.value.bill ?: return
        val targetItem = current.items.find { it.id == itemId } ?: return
        viewModelScope.launch {
            val updatedItems = current.items.map {
                if (it.id == itemId) it.copy(category = newCategory) else it
            }
            val updated = current.copy(items = updatedItems)
            billRepository.saveBill(updated)
            // Save user override for item
            userPreferencesRepository.saveCategoryOverride(targetItem.name, newCategory.displayName)
        }
    }

    fun deleteBill(billId: String, onDeleted: () -> Unit) {
        viewModelScope.launch {
            billRepository.deleteBill(billId)
            onDeleted()
        }
    }
}
