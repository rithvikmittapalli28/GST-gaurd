package com.billguard.app.presentation.navigation

sealed class Screen(val route: String) {
    data object Onboarding : Screen("onboarding")
    data object Home : Screen("home")
    data object Scan : Screen("scan")
    data object BillReview : Screen("bill_review")
    data object VerificationResult : Screen("verification_result/{billId}") {
        fun createRoute(billId: String) = "verification_result/$billId"
    }
    data object BillDetail : Screen("bill_detail/{billId}") {
        fun createRoute(billId: String) = "bill_detail/$billId"
    }
    data object Insights : Screen("insights")
    data object ShopDetail : Screen("shop_detail/{gstin}") {
        fun createRoute(gstin: String) = "shop_detail/$gstin"
    }
    data object Settings : Screen("settings")
}
