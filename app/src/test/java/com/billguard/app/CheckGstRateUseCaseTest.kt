package com.billguard.app

import com.billguard.app.domain.model.*
import com.billguard.app.domain.repo.RateRepository
import com.billguard.app.domain.service.LlmService
import com.billguard.app.domain.usecase.CheckGstRateUseCase
import com.billguard.app.domain.usecase.ClassifyItemsUseCase
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CheckGstRateUseCaseTest {

    private val useCase = CheckGstRateUseCase()

    private val excelRates = listOf(
        RateEntry(1, "0401", "Ultra-High Temperature (UHT) milk", "Groceries", 0.0, null, "2017-07-01", null),
        RateEntry(2, "0406", "Chena or paneer, pre-packaged and labelled", "Groceries", 0.0, null, "2017-07-01", null),
        RateEntry(3, "0406", "Cheese", "Groceries", 5.0, null, "2017-07-01", null),
        RateEntry(4, "1905", "Pizza bread, khakhra, chapathi, roti", "Groceries", 0.0, null, "2017-07-01", null),
        RateEntry(5, "1905", "Pastry, cakes, biscuits", "Groceries", 5.0, null, "2017-07-01", null),
        RateEntry(6, "2106", "Namkeens, food preparations, amla masala", "Groceries", 5.0, null, "2017-07-01", null),
        RateEntry(7, "2202", "Aerated waters and cold drinks", "Groceries", 40.0, null, "2017-07-01", null),
        RateEntry(8, "3004", "Medicaments, paracetamol, tablets", "Medical", 5.0, null, "2017-07-01", null),
        RateEntry(9, "3401", "Toilet soap bars and cakes", "Personal Care", 5.0, null, "2017-07-01", null),
        RateEntry(10, "4820", "Exercise book and notebooks", "Education", 0.0, null, "2017-07-01", null),
        RateEntry(11, "61", "Knitted apparel <= 2500 per piece", "Clothing & Footwear", 5.0, 2500.0, "2017-07-01", null),
        RateEntry(12, "61", "Knitted apparel > 2500 per piece", "Clothing & Footwear", 18.0, null, "2017-07-01", null),
        RateEntry(13, "64", "Footwear <= 2500 per pair", "Clothing & Footwear", 5.0, 2500.0, "2017-07-01", null),
        RateEntry(14, "64", "Footwear > 2500 per pair", "Clothing & Footwear", 18.0, null, "2017-07-01", null),
        RateEntry(15, "8528", "Television sets, LCD LED TV, monitors", "Electronics", 18.0, null, "2017-07-01", null)
    )

    private val dummyGstin = GstinValidationResult(
        isValidFormat = true,
        isChecksumValid = true,
        isValidStateCode = true,
        stateName = "Karnataka",
        record = GstinRecord("29AAAAA0000A1ZY", "Test Store", "Test Store", "Active", "Regular", "29", "Karnataka"),
        storeNameMatchScore = 1.0f
    )

    @Test
    fun testPriceThresholdSlab_ApparelUnder2500AndAbove2500PerExcelSheet() {
        val under2500 = BillItem(
            id = "1", billId = "b1", name = "Cotton T-Shirt", quantity = 1.0,
            unitPrice = 2000.0, taxableValue = 2000.0, gstRateCharged = 12.0,
            cgst = 120.0, sgst = 120.0, igst = null, lineTotal = 2240.0, hsnCode = "6109"
        )
        val over2500 = BillItem(
            id = "2", billId = "b1", name = "Designer Jacket", quantity = 1.0,
            unitPrice = 3000.0, taxableValue = 3000.0, gstRateCharged = 18.0,
            cgst = 270.0, sgst = 270.0, igst = null, lineTotal = 3540.0, hsnCode = "6101"
        )

        val bill = Bill(id = "b1", gstin = "29AAAAA0000A1ZY", storeName = "Fashion", invoiceNumber = "1", invoiceDate = "2026-12-01", totalTax = 780.0, grandTotal = 5780.0)
        val result = useCase(bill, dummyGstin, listOf(under2500, over2500), excelRates)

        assertEquals(VerificationStatus.POSSIBLE_RATE_MISMATCH, result.overallStatus)
        // Cotton T-shirt <= 2500 expects 5% per Excel sheet, charged 12% -> 2000 * 7% = 140.0 overcharge
        assertEquals(5.0, result.itemBreakdowns[0].expectedRate ?: -1.0, 0.01)
        assertTrue(result.itemBreakdowns[0].hasMismatch)
        assertEquals(140.0, result.itemBreakdowns[0].possibleOvercharge, 0.01)

        // Designer Jacket > 2500 expects 18% -> no mismatch
        assertEquals(18.0, result.itemBreakdowns[1].expectedRate ?: -1.0, 0.01)
        assertFalse(result.itemBreakdowns[1].hasMismatch)
    }

    @Test
    fun testDisambiguatesSameHsn_PaneerZeroPercentVsCheeseFivePercent() = runBlocking {
        val rateRepo = mockk<RateRepository>()
        coEvery { rateRepo.getAllRates() } returns excelRates
        val llmService = mockk<LlmService>(relaxed = true)
        val classifier = ClassifyItemsUseCase(rateRepo, llmService)

        val paneer = classifier(
            BillItem("p1", "b2", "Amul Fresh Paneer", 1.0, 100.0, 100.0, 5.0, null, null, null, 105.0, hsnCode = "0406")
        )
        val cheese = classifier(
            BillItem("c1", "b2", "Amul Processed Cheese", 1.0, 100.0, 100.0, 5.0, null, null, null, 105.0, hsnCode = "0406")
        )

        assertEquals(0.0, paneer.expectedGstRate ?: -1.0, 0.01)
        assertEquals(5.0, cheese.expectedGstRate ?: -1.0, 0.01)
        assertEquals(ExpenseCategory.GROCERIES, paneer.category)
        assertEquals(ExpenseCategory.GROCERIES, cheese.category)

        val bill = Bill("b2", "29AAAAA0000A1ZY", "Dairy Mart", "2", "2026-12-01", 9.76, 210.0)
        val result = useCase(bill, dummyGstin, listOf(paneer, cheese), excelRates)

        // Charging 5% on Paneer (0% Nil in Excel) must be flagged!
        assertTrue(result.itemBreakdowns[0].hasMismatch)
        assertFalse(result.itemBreakdowns[1].hasMismatch)
    }

    @Test
    fun testHealthPersonalCareAndElectronicsRatesFromExcelSheet() = runBlocking {
        val rateRepo = mockk<RateRepository>()
        coEvery { rateRepo.getAllRates() } returns excelRates
        val llmService = mockk<LlmService>(relaxed = true)
        val classifier = ClassifyItemsUseCase(rateRepo, llmService)

        val medicine = classifier(BillItem("m1", "b3", "Paracetamol Tablet", 1.0, 100.0, 100.0, 12.0, null, null, null, 112.0))
        val soap = classifier(BillItem("s1", "b3", "Dove Toilet Soap", 1.0, 100.0, 100.0, 18.0, null, null, null, 118.0))
        val tv = classifier(BillItem("t1", "b3", "Samsung LED TV", 1.0, 30000.0, 30000.0, 18.0, null, null, null, 35400.0))
        val notebook = classifier(BillItem("n1", "b3", "Classmate Notebook", 1.0, 60.0, 60.0, 0.0, null, null, null, 60.0))

        assertEquals(ExpenseCategory.MEDICAL, medicine.category)
        assertEquals(5.0, medicine.expectedGstRate ?: -1.0, 0.01)

        assertEquals(ExpenseCategory.PERSONAL_CARE, soap.category)
        assertEquals(5.0, soap.expectedGstRate ?: -1.0, 0.01)

        assertEquals(ExpenseCategory.ELECTRONICS, tv.category)
        assertEquals(18.0, tv.expectedGstRate ?: -1.0, 0.01)

        assertEquals(ExpenseCategory.EDUCATION, notebook.category)
        assertEquals(0.0, notebook.expectedGstRate ?: -1.0, 0.01)

        val bill = Bill("b3", "29AAAAA0000A1ZY", "Mega Store", "3", "2026-12-01", 5430.0, 35690.0)
        val result = useCase(bill, dummyGstin, listOf(medicine, soap, tv, notebook), excelRates)

        // Medicine charged 12% instead of 5% (+7), Soap charged 18% instead of 5% (+13) -> total ₹20 overcharge
        assertEquals(VerificationStatus.POSSIBLE_RATE_MISMATCH, result.overallStatus)
        assertEquals(20.0, result.totalPossibleOvercharge, 0.01)
        assertFalse(result.itemBreakdowns[2].hasMismatch) // TV at 18% OK
        assertFalse(result.itemBreakdowns[3].hasMismatch) // Notebook at 0% OK
    }

    @Test
    fun testCompositionSchemeSeller_ChargingGstFlagged() {
        val item = BillItem(
            id = "2", billId = "b2", name = "Tea", quantity = 2.0,
            unitPrice = 50.0, taxableValue = 100.0, gstRateCharged = 5.0,
            cgst = 2.5, sgst = 2.5, igst = null, lineTotal = 105.0, hsnCode = "9963"
        )
        val bill = Bill(id = "b2", gstin = "36AABCS1429B1ZB", storeName = "Tea Stall", invoiceNumber = "5", invoiceDate = "2024-01-15", totalTax = 5.0, grandTotal = 105.0)
        val compositionRecord = GstinRecord("36AABCS1429B1ZB", "TEA STALL", "Tea Stall", "Active", "Composition", "36", "Telangana")
        val gstinValidation = GstinValidationResult(true, true, true, "Telangana", compositionRecord, 1.0f)

        val result = useCase(bill, gstinValidation, listOf(item), excelRates)

        assertEquals(VerificationStatus.POSSIBLE_RATE_MISMATCH, result.overallStatus)
        assertTrue(result.notes.any { it.contains("Composition Scheme") })
        assertEquals(5.0, result.totalPossibleOvercharge, 0.01)
    }

    @Test
    fun testAmlaMasalaWithGarbledHsn0406_StillExpected5Percent() = runBlocking {
        val rateRepo = mockk<RateRepository>()
        coEvery { rateRepo.getAllRates() } returns excelRates
        val llmService = mockk<LlmService>(relaxed = true)
        val classifier = ClassifyItemsUseCase(rateRepo, llmService)

        val amlaMasala = classifier(
            BillItem("a1", "b4", "AMLA MASALA", 0.112, 470.0, 52.64, 5.0, null, null, null, 52.64, hsnCode = "0406")
        )
        assertEquals(ExpenseCategory.GROCERIES, amlaMasala.category)
        assertEquals(5.0, amlaMasala.expectedGstRate ?: -1.0, 0.01)
    }

    @Test
    fun testMixedSlabBill_PerItemTaxSumVerifiedWithoutFlatRateAssumption() {
        // Receipt has 0% Paneer (100), 5% Biscuits (200 -> 10 GST), 18% Monitor (1000 -> 180 GST)
        // Total GST at bottom = 190.00 (no inline Tax% column printed per line)
        val paneer = BillItem("1", "b5", "Paneer", 1.0, 100.0, 100.0, null, null, null, null, 100.0, "0406", expectedGstRate = 0.0, category = ExpenseCategory.GROCERIES)
        val biscuits = BillItem("2", "b5", "Biscuits", 1.0, 200.0, 200.0, null, null, null, null, 200.0, "1905", expectedGstRate = 5.0, category = ExpenseCategory.GROCERIES)
        val monitor = BillItem("3", "b5", "Monitor", 1.0, 1000.0, 1000.0, null, null, null, null, 1000.0, "8528", expectedGstRate = 18.0, category = ExpenseCategory.ELECTRONICS)

        val validMixedBill = Bill("b5", "29AAAAA0000A1ZY", "Mega Mart", "10", "2026-12-01", totalTax = 190.0, grandTotal = 1490.0)
        val validResult = useCase(validMixedBill, dummyGstin, listOf(paneer, biscuits, monitor), excelRates)
        assertEquals(VerificationStatus.NO_ISSUES_FOUND, validResult.overallStatus)
        assertEquals(0.0, validResult.totalPossibleOvercharge, 0.01)

        // If shop instead overcharged flat 18% on everything (234.00 instead of 190.00 -> +44.00 excess)
        val overchargedBill = Bill("b5", "29AAAAA0000A1ZY", "Mega Mart", "10", "2026-12-01", totalTax = 234.0, grandTotal = 1534.0)
        val mismatchResult = useCase(overchargedBill, dummyGstin, listOf(paneer, biscuits, monitor), excelRates)
        assertEquals(VerificationStatus.POSSIBLE_RATE_MISMATCH, mismatchResult.overallStatus)
        assertEquals(44.0, mismatchResult.totalPossibleOvercharge, 0.01)
    }
}
