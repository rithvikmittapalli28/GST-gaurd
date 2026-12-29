package com.billguard.app.domain.model

data class BillItem(
    val id: String,
    val billId: String,
    val name: String,
    val quantity: Double,
    val unitPrice: Double,
    val taxableValue: Double,
    val gstRateCharged: Double?,
    val cgst: Double?,
    val sgst: Double?,
    val igst: Double?,
    val lineTotal: Double,
    val hsnCode: String? = null,
    val expectedGstRate: Double? = null,
    val possibleOverchargeAmount: Double = 0.0,
    val category: ExpenseCategory = ExpenseCategory.OTHER,
    val hasRateMismatch: Boolean = false
)
