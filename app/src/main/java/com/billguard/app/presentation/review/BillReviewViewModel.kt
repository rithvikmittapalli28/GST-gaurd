package com.billguard.app.presentation.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.BillItem
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.repo.BillRepository
import com.billguard.app.domain.repo.RateRepository
import com.billguard.app.domain.usecase.CategorizeBillUseCase
import com.billguard.app.domain.usecase.CheckGstRateUseCase
import com.billguard.app.domain.usecase.ClassifyItemsUseCase
import com.billguard.app.domain.usecase.UpdateTrustScoreUseCase
import com.billguard.app.domain.usecase.ValidateGstinUseCase
import com.billguard.app.presentation.scan.CurrentScannedBillHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class BillReviewUiState(
    val bill: Bill? = null,
    val storeName: String = "",
    val gstin: String = "",
    val invoiceNumber: String = "",
    val invoiceDate: String = "",
    val grandTotal: String = "",
    val totalTax: String = "",
    val items: List<BillItem> = emptyList(),
    val isVerifying: Boolean = false
)

@HiltViewModel
class BillReviewViewModel @Inject constructor(
    private val validateGstinUseCase: ValidateGstinUseCase,
    private val classifyItemsUseCase: ClassifyItemsUseCase,
    private val checkGstRateUseCase: CheckGstRateUseCase,
    private val categorizeBillUseCase: CategorizeBillUseCase,
    private val updateTrustScoreUseCase: UpdateTrustScoreUseCase,
    private val billRepository: BillRepository,
    private val rateRepository: RateRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BillReviewUiState())
    val uiState = _uiState.asStateFlow()

    init {
        val current = CurrentScannedBillHolder.currentBill
        if (current != null) {
            _uiState.update {
                it.copy(
                    bill = current,
                    storeName = current.storeName.orEmpty(),
                    gstin = current.gstin.orEmpty(),
                    invoiceNumber = current.invoiceNumber.orEmpty(),
                    invoiceDate = current.invoiceDate.orEmpty(),
                    grandTotal = (current.grandTotal ?: "").toString(),
                    totalTax = (current.totalTax ?: "").toString(),
                    items = current.items
                )
            }
        }
    }

    fun onStoreNameChanged(name: String) = _uiState.update { it.copy(storeName = name) }
    fun onGstinChanged(gstin: String) = _uiState.update { it.copy(gstin = gstin) }
    fun onInvoiceNumberChanged(num: String) = _uiState.update { it.copy(invoiceNumber = num) }
    fun onInvoiceDateChanged(date: String) = _uiState.update { it.copy(invoiceDate = date) }
    fun onGrandTotalChanged(total: String) = _uiState.update { it.copy(grandTotal = total) }
    fun onTotalTaxChanged(tax: String) = _uiState.update { it.copy(totalTax = tax) }

    fun onAddItem(name: String, quantity: Double, unitPrice: Double, rate: Double, hsnCode: String? = null) {
        val safeQty = if (quantity > 0.0) quantity else 1.0
        val lineTotal = unitPrice * safeQty
        val taxable = if (rate > 0.0) lineTotal / (1.0 + rate / 100.0) else lineTotal
        val newItem = BillItem(
            id = UUID.randomUUID().toString(),
            billId = _uiState.value.bill?.id ?: UUID.randomUUID().toString(),
            name = name.trim(),
            quantity = safeQty,
            unitPrice = unitPrice,
            taxableValue = taxable,
            gstRateCharged = rate,
            cgst = (taxable * (rate / 200.0)),
            sgst = (taxable * (rate / 200.0)),
            igst = null,
            lineTotal = lineTotal,
            hsnCode = hsnCode?.trim()?.takeIf { it.isNotBlank() }
        )
        _uiState.update { it.copy(items = it.items + newItem) }
    }

    fun onUpdateItem(
        itemId: String,
        name: String,
        quantity: Double,
        lineTotal: Double,
        rate: Double,
        hsnCode: String?
    ) {
        val safeQty = if (quantity > 0.0) quantity else 1.0
        val taxable = if (rate > 0.0) lineTotal / (1.0 + rate / 100.0) else lineTotal
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == itemId) {
                        item.copy(
                            name = name.trim(),
                            quantity = safeQty,
                            unitPrice = lineTotal / safeQty,
                            taxableValue = taxable,
                            gstRateCharged = rate,
                            lineTotal = lineTotal,
                            hsnCode = hsnCode?.trim()?.takeIf { it.isNotBlank() }
                        )
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun onRemoveItem(itemId: String) {
        _uiState.update { state ->
            state.copy(items = state.items.filterNot { it.id == itemId })
        }
    }

    fun runVerification(onComplete: (String) -> Unit) {
        val state = _uiState.value
        val billId = state.bill?.id ?: UUID.randomUUID().toString()

        viewModelScope.launch {
            _uiState.update { it.copy(isVerifying = true) }

            // 1. Validate GSTIN
            val gstinValidation = validateGstinUseCase(state.gstin, state.storeName)

            // 2. Classify items & apply keyword/override categorization
            val classifiedItems = state.items.map { item ->
                val classified = classifyItemsUseCase(item, state.storeName)
                val overrideOrKeyword = categorizeBillUseCase.categorizeItem(classified, state.storeName)
                when {
                    overrideOrKeyword.source == "OVERRIDE" ->
                        classified.copy(category = overrideOrKeyword.category)
                    classified.category == ExpenseCategory.OTHER && overrideOrKeyword.category != ExpenseCategory.OTHER ->
                        classified.copy(category = overrideOrKeyword.category)
                    else -> classified
                }
            }

            // 3. Derive bill primary category
            val tempBill = Bill(
                id = billId,
                gstin = state.gstin.ifBlank { null },
                storeName = state.storeName.ifBlank { null },
                invoiceNumber = state.invoiceNumber.ifBlank { null },
                invoiceDate = state.invoiceDate.ifBlank { null },
                totalTax = state.totalTax.toDoubleOrNull(),
                grandTotal = state.grandTotal.toDoubleOrNull(),
                items = classifiedItems
            )
            val primaryCat = categorizeBillUseCase.derivePrimaryCategory(tempBill, classifiedItems)

            // 4. Check GST rates against Excel-backed database
            val allRates = rateRepository.getAllRates()
            val verificationResult = checkGstRateUseCase(tempBill, gstinValidation, classifiedItems, allRates)

            // 5. Sync calculated rates & overcharges onto items
            val finalizedItems = classifiedItems.map { item ->
                val breakdown = verificationResult.itemBreakdowns.find { it.itemId == item.id }
                item.copy(
                    gstRateCharged = breakdown?.chargedRate ?: item.gstRateCharged,
                    expectedGstRate = breakdown?.expectedRate ?: item.expectedGstRate,
                    possibleOverchargeAmount = breakdown?.possibleOvercharge ?: 0.0,
                    hasRateMismatch = breakdown?.hasMismatch ?: false
                )
            }

            val finalBill = tempBill.copy(
                primaryCategory = primaryCat,
                overallStatus = verificationResult.overallStatus,
                totalPossibleOvercharge = verificationResult.totalPossibleOvercharge,
                items = finalizedItems
            )

            // 6. Save Bill and Verification Result to encrypted database
            billRepository.saveBill(finalBill)
            billRepository.saveVerificationResult(verificationResult)

            // 7. Queue trust score update if consent given
            updateTrustScoreUseCase(finalBill, verificationResult)

            _uiState.update { it.copy(isVerifying = false) }
            onComplete(billId)
        }
    }
}
