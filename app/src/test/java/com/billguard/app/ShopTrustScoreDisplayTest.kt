package com.billguard.app

import com.billguard.app.domain.model.ShopTrustScore
import org.junit.Assert.*
import org.junit.Test

class ShopTrustScoreDisplayTest {

    @Test
    fun testThresholdUnder5_ShowsNotEnoughData() {
        val score = ShopTrustScore(
            gstin = "29AAAAA0000A1ZY",
            totalBillsChecked = 3,
            billsWithNoIssues = 2,
            billsWithPossibleRateMismatch = 1,
            gstinStatusIssues = 0,
            calculationInconsistencies = 0,
            lastCheckedDate = "2024-05-10",
            distinctUsersCount = 3
        )

        assertFalse(score.isEligibleForDisplay)
        assertEquals("Not enough data yet", score.getFactualSummary())
    }

    @Test
    fun testThreshold5OrMore_ShowsFactualSentence() {
        val score = ShopTrustScore(
            gstin = "29AAAAA0000A1ZY",
            totalBillsChecked = 40,
            billsWithNoIssues = 28,
            billsWithPossibleRateMismatch = 12,
            gstinStatusIssues = 0,
            calculationInconsistencies = 0,
            lastCheckedDate = "2024-05-10",
            distinctUsersCount = 15
        )

        assertTrue(score.isEligibleForDisplay)
        val expected = "12 of 40 bills checked for this shop showed a possible rate mismatch (last 12 months)."
        assertEquals(expected, score.getFactualSummary())
        assertFalse(score.getFactualSummary().contains("scam", ignoreCase = true))
        assertFalse(score.getFactualSummary().contains("fraud", ignoreCase = true))
    }
}
