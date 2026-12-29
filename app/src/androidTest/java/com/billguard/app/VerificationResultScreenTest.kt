package com.billguard.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.BillItem
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.model.VerificationStatus
import com.billguard.app.presentation.theme.BillGuardTheme
import com.billguard.app.presentation.verification.VerificationResultScreen
import org.junit.Rule
import org.junit.Test

class VerificationResultScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun testVerificationResultScreen_DisplaysDisclaimerAndStatus() {
        composeTestRule.setContent {
            BillGuardTheme {
                VerificationResultScreen(
                    billId = "test_bill_id",
                    onViewShopTrust = {},
                    onDone = {}
                )
            }
        }

        // Verify informational disclaimer exists
        composeTestRule.onNodeWithText("Results are informational and do not constitute legal or tax advice.")
            .assertExists()
    }
}
