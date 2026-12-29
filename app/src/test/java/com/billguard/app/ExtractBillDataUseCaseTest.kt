package com.billguard.app

import com.billguard.app.data.remote.service.MlKitOcrService
import com.billguard.app.data.remote.service.OcrBoundingBox
import com.billguard.app.data.remote.service.OcrSegment
import com.billguard.app.domain.service.LlmService
import com.billguard.app.domain.service.OcrService
import com.billguard.app.domain.usecase.ExtractBillDataUseCase
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ExtractBillDataUseCaseTest {

    private val ocrService = mockk<OcrService>()
    private val llmService = mockk<LlmService>()
    private lateinit var useCase: ExtractBillDataUseCase

    @Before
    fun setup() {
        useCase = ExtractBillDataUseCase(ocrService, llmService)
    }

    @Test
    fun parseHeuristically_extractsAjfanDatesAndNutsThermalBillAccurately() {
        val ajfanBillText = """
            AJFAN DATES AND NUTS
            ROYAL SQUARE, GROUND FLOOR,
            BLOCK 1, NO 156, AGARA VILLAGE
            KANAKAPURA - 560121 / 560073
            560073
            G.S.T. : 29AHDPK2903L1Z9
            Mob: 8951900634 Email: customercare@ajfan.in

            Bill#: SC27139101 Date: 20-11-2026 18:31
            To: ROHITH
            Mobile No 9948124901
            Description
            HSN Qty Rate Tax% Total
            DRIED AMLA
            1901 0.102 350.00 5.00 35.70
            AMLA MASALA
            0406 0.112 470.00 5.00 52.64
            PUMPKIN SEED PLAIN
            1212 0.136 1100.00 5.00 149.60
            MAKANA CHEEZY PLEEZY
            7004 0.130 2050.00 5.00 263.50
            Sub Total 501.44
            Roundoff -0.44
            Total 501.00
            Discount 0.00
            Grand Total 501.00
            GST% Base Amt. CGST SGST
            GST5 476.67 11.91 11.91
            476.67 11.91 11.91
            PAYMENT SUMMARY:
            BHIM UPI 501.00
            No.of.Items 4.00
            THANK YOU
        """.trimIndent()

        val bill = useCase.parseHeuristically(ajfanBillText)

        assertNotNull(bill.storeName)
        assertEquals("AJFAN DATES AND NUTS", bill.storeName)
        assertEquals("29AHDPK2903L1Z9", bill.gstin)
        assertEquals("2026-11-20", bill.invoiceDate)
        assertEquals("SC27139101", bill.invoiceNumber)
        assertEquals(501.00, bill.grandTotal ?: 0.0, 0.01)
        assertEquals(23.82, bill.totalTax ?: 0.0, 0.01)
        assertEquals(4, bill.items.size)

        val item1 = bill.items[0]
        assertEquals("DRIED AMLA", item1.name)
        assertEquals("1901", item1.hsnCode)
        assertEquals(0.102, item1.quantity, 0.001)
        assertEquals(350.00, item1.unitPrice, 0.01)
        assertEquals(5.0, item1.gstRateCharged ?: 0.0, 0.01)
        assertEquals(35.70, item1.lineTotal, 0.01)

        val item3 = bill.items[2]
        assertEquals("PUMPKIN SEED PLAIN", item3.name)
        assertEquals("1212", item3.hsnCode)
        assertEquals(149.60, item3.lineTotal, 0.01)

        val item4 = bill.items[3]
        assertEquals("MAKANA CHEEZY PLEEZY", item4.name)
        assertEquals(263.50, item4.lineTotal, 0.01)
    }

    @Test
    fun parseHeuristically_handlesSingleLinePackSizesAndTaxExclusiveBillSummary() {
        val supermarketText = """
            FRESH MART SUPERMARKET
            12 MG ROAD, BENGALURU - 560001
            GSTIN: 29AABCF1234D1Z5
            Invoice No: FM-8821 Date: 10/12/2026
            Item Description Qty Rate Amount
            1. AMUL BUTTER 500G 2 270.00 540.00
            2. MEN COTTON SHIRT 1 1200.00 1200.00
            3. DOLO 650MG TABLET 1 30.00 30.00
            Sub Total 1770.00
            CGST @ 2.5% 44.25
            SGST @ 2.5% 44.25
            Grand Total 1858.50
            THANK YOU
        """.trimIndent()

        val bill = useCase.parseHeuristically(supermarketText)

        assertEquals("FRESH MART SUPERMARKET", bill.storeName)
        assertEquals("29AABCF1234D1Z5", bill.gstin)
        assertEquals("FM-8821", bill.invoiceNumber)
        assertEquals("2026-12-10", bill.invoiceDate)
        assertEquals(88.50, bill.totalTax ?: 0.0, 0.01)
        assertEquals(1858.50, bill.grandTotal ?: 0.0, 0.01)
        assertEquals(3, bill.items.size)

        // Ensure 500G was NOT mistaken for price and 5% GST propagated from CGST 2.5% + SGST 2.5%
        assertEquals("AMUL BUTTER 500G", bill.items[0].name)
        assertEquals(2.0, bill.items[0].quantity, 0.01)
        assertEquals(540.0, bill.items[0].taxableValue, 0.01)
        assertEquals(5.0, bill.items[0].gstRateCharged ?: 0.0, 0.01)

        // Ensure 1200.00 was NOT eaten as an HSN code
        assertEquals("MEN COTTON SHIRT", bill.items[1].name)
        assertNull(bill.items[1].hsnCode)
        assertEquals(1200.0, bill.items[1].taxableValue, 0.01)
        assertEquals(5.0, bill.items[1].gstRateCharged ?: 0.0, 0.01)

        // Ensure 650MG dosage stayed part of item name
        assertEquals("DOLO 650MG TABLET", bill.items[2].name)
        assertEquals(30.0, bill.items[2].taxableValue, 0.01)
    }

    @Test
    fun clusterSegmentsIntoRows_reconstructsMultiColumnThermalReceiptInReadingOrder() {
        // Simulated scrambled ML Kit column blocks (totals passed before labels, out of Y order)
        val segments = listOf(
            OcrSegment("501.00", OcrBoundingBox(300, 400, 390, 425)),
            OcrSegment("Grand Total", OcrBoundingBox(20, 402, 160, 424)),
            OcrSegment("1901", OcrBoundingBox(20, 200, 70, 220)),
            OcrSegment("35.70", OcrBoundingBox(320, 201, 390, 221)),
            OcrSegment("0.102 350.00 5.00", OcrBoundingBox(90, 200, 280, 220)),
            OcrSegment("DRIED AMLA", OcrBoundingBox(20, 170, 160, 192)),
            OcrSegment("AJFAN DATES AND NUTS", OcrBoundingBox(40, 20, 340, 50))
        )

        val reconstructed = MlKitOcrService.clusterSegmentsIntoRows(segments)
        val lines = reconstructed.lines()

        assertEquals(4, lines.size)
        assertEquals("AJFAN DATES AND NUTS", lines[0])
        assertEquals("DRIED AMLA", lines[1])
        assertEquals("1901 0.102 350.00 5.00 35.70", lines[2])
        assertEquals("Grand Total 501.00", lines[3])
    }

    @Test
    fun parseHeuristically_recoversShadowedTaxAndPreventsFooterLeakageOnGarbledAjfanBill() {
        // Simulates exact OCR degradation seen in real photo with shadow across center & bottom
        val garbledShadowBill = """
            AJFAN DATES AND NUTS
            PIRGAL SOUARE, GROUND FLOOR,
            BLOCK 10, NO. 158, AGARA VILLAGE
            KANAKAPURA - 560121 / 560073
            G.S.T. : 29AHDPK2903L1Z9
            Mob: 8951900634 Email: customercare@ajfan.in
            Bill#: SC27139101 Date: 20-11-2026 18:31
            Description HSN Qty Rate Tax% Total
            ORIED AMLA
            1901 0.102 380.00 5.00 38.76
            AMLA MASALA
            0406 0.112 470.00 52.64
            PUMPKIN SEED PLAIN
            1212 0.106 1100.00 5.00 116.60
            MAKANA CUEEZY PLEEZY
            7004 0.130 2250.00 5.00 292.50
            Sab Total 500.50
            Roumdoff -0.50
            Total 501.00
            Grand Total 501.00
            GST% Base Amt. CGST SGST
            GST5 476.67 11.91
            476.67 11.91 11.91
            PAYMENT SUMMARY:
            BHIM UPI 501.00
            No.of.Items 4.00
            THANK YOU
        """.trimIndent()

        val bill = useCase.parseHeuristically(garbledShadowBill)

        assertEquals("AJFAN DATES AND NUTS", bill.storeName)
        assertEquals(501.00, bill.grandTotal ?: 0.0, 0.01)
        // Must recover 23.82 (11.91 + 11.91), NOT 11.91 and NOT double-count 47.64!
        assertEquals(23.82, bill.totalTax ?: 0.0, 0.01)
        // Must have exactly 4 items (no footer noise causing "Items (7)")
        assertEquals(4, bill.items.size)
        // Shadow-clipped AMLA MASALA must recover 5.0% via residual tax calculation
        assertEquals(5.0, bill.items[1].gstRateCharged ?: -1.0, 0.01)
    }

    @Test
    fun clusterSegmentsIntoRows_neverMergesVerticallyStackedHeaderLines() {
        val stackedSegments = listOf(
            OcrSegment("AJFAN DATES AND NUTS", OcrBoundingBox(50, 20, 400, 50)),
            OcrSegment("PIRGAL SOUARE, GROUND FLOOR", OcrBoundingBox(60, 48, 390, 74)),
            OcrSegment("BLOCK 10, NO. 158, AGARA VILLAGE", OcrBoundingBox(55, 72, 395, 98))
        )

        val lines = MlKitOcrService.clusterSegmentsIntoRows(stackedSegments).lines()
        assertEquals(3, lines.size)
        assertEquals("AJFAN DATES AND NUTS", lines[0])
    }
}
