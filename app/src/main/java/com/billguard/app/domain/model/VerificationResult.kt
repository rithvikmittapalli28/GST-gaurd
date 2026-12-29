package com.billguard.app.domain.model

data class VerificationResult(
    val billId: String,
    val gstin: String?,
    val overallStatus: VerificationStatus,
    val isGstinValid: Boolean,
    val gstinStatus: String?,
    val isCompositionScheme: Boolean,
    val storeNameMatchScore: Float,
    val totalPossibleOvercharge: Double,
    val calculationConsistent: Boolean,
    val itemBreakdowns: List<ItemVerificationBreakdown>,
    val notes: List<String> = emptyList()
)

data class ItemVerificationBreakdown(
    val itemId: String,
    val itemName: String,
    val chargedRate: Double?,
    val expectedRate: Double?,
    val taxableValue: Double,
    val possibleOvercharge: Double,
    val hasMismatch: Boolean,
    val hsnCode: String?,
    val category: ExpenseCategory
)
