package com.billguard.app.domain.model

data class Bill(
    val id: String,
    val gstin: String?,
    val storeName: String?,
    val invoiceNumber: String?,
    val invoiceDate: String?, // YYYY-MM-DD
    val totalTax: Double?,
    val grandTotal: Double?,
    val primaryCategory: ExpenseCategory = ExpenseCategory.OTHER,
    val items: List<BillItem> = emptyList(),
    val overallStatus: VerificationStatus = VerificationStatus.NEEDS_REVIEW,
    val totalPossibleOvercharge: Double = 0.0,
    val createdAtTimestamp: Long = System.currentTimeMillis()
)

enum class VerificationStatus {
    NO_ISSUES_FOUND,
    POSSIBLE_RATE_MISMATCH,
    COULD_NOT_VERIFY,
    NEEDS_REVIEW
}
