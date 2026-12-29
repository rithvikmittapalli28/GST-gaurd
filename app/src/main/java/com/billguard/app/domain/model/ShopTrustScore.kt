package com.billguard.app.domain.model

data class ShopTrustScore(
    val gstin: String,
    val totalBillsChecked: Int,
    val billsWithNoIssues: Int,
    val billsWithPossibleRateMismatch: Int,
    val gstinStatusIssues: Int,
    val calculationInconsistencies: Int,
    val lastCheckedDate: String,
    val distinctUsersCount: Int,
    val hasActiveDispute: Boolean = false
) {
    val isEligibleForDisplay: Boolean
        get() = distinctUsersCount >= 5

    fun getFactualSummary(): String {
        return if (!isEligibleForDisplay) {
            "Not enough data yet"
        } else {
            "$billsWithPossibleRateMismatch of $totalBillsChecked bills checked for this shop showed a possible rate mismatch (last 12 months)."
        }
    }
}
