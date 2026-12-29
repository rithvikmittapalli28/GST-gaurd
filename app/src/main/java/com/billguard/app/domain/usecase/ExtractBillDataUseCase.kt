package com.billguard.app.domain.usecase

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.BillItem
import com.billguard.app.domain.model.StrictBillJson
import com.billguard.app.domain.model.VerificationStatus
import com.billguard.app.domain.service.LlmService
import com.billguard.app.domain.service.OcrService
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import java.util.regex.Pattern
import javax.inject.Inject
import kotlin.math.abs

class ExtractBillDataUseCase @Inject constructor(
    private val ocrService: OcrService,
    private val llmService: LlmService,
    @ApplicationContext private val context: Context? = null
) {

    constructor(ocrService: OcrService, llmService: LlmService) : this(ocrService, llmService, null)

    private val gstinRegex = Pattern.compile("\\b([0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1})\\b")
    private val dateRegexIso = Pattern.compile("\\b(\\d{4}[/-]\\d{1,2}[/-]\\d{1,2})\\b")
    private val dateRegexDmy = Pattern.compile("\\b(\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4})\\b")
    private val dateRegexNamed = Pattern.compile("(?i)\\b(\\d{1,2}[\\s\\-/]+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[\\s,\\-/]+\\d{2,4})\\b")
    private val invoiceNoRegex = Pattern.compile("(?i)(?:bill\\s*(?:no\\.?|#)|inv(?:oice)?\\s*(?:no\\.?|#)|receipt\\s*(?:no\\.?|#)|order\\s*(?:id|#))\\s*[:\\-]?\\s*([A-Za-z0-9/\\-_]{2,})")

    private val packUnitRegex = Regex("(?i)\\b\\d+(?:\\.\\d+)?\\s*(?:mg|mcg|g|gm|gms|kg|ml|ltr|litre|l|oz|pcs|pc|pack|pck|pkt|tab|tabs|cap|caps|cm|mm|inch|ft|watt|watts|w|mah|gb|tb|mp|v|kva|ton)\\b")

    private val standardGstSlabs = listOf(0.0, 5.0, 12.0, 18.0, 28.0, 40.0)

    suspend operator fun invoke(imageUri: Uri): Result<Bill> {
        val ocrResult = ocrService.recognizeTextFromUri(imageUri)
        if (ocrResult.isFailure) {
            return Result.failure(ocrResult.exceptionOrNull() ?: Exception("OCR recognition failed"))
        }

        val rawText = ocrResult.getOrNull().orEmpty()
        val localBill = parseHeuristically(rawText)

        // Try multimodal LLM extraction (image + spatial OCR text) when API key is configured
        val compressedImage = loadCompressedJpeg(imageUri)
        val llmResult = if (compressedImage != null) {
            llmService.extractBillFromImageAndText(compressedImage, "image/jpeg", rawText)
        } else {
            llmService.extractBillFromRawText(rawText)
        }

        if (llmResult.isSuccess) {
            val json = llmResult.getOrThrow()
            val mergedBill = mapStrictJsonToBill(json, localBill)
            val finalItems = if (mergedBill.items.isNotEmpty()) mergedBill.items else localBill.items
            val finalTotal = if (mergedBill.grandTotal != null && mergedBill.grandTotal > 0.0) {
                mergedBill.grandTotal
            } else {
                localBill.grandTotal
            }
            val summary = extractTaxSummary(rawText.lines())
            val reconciled = reconcileBillMathAndTaxes(
                bill = mergedBill.copy(items = finalItems, grandTotal = finalTotal),
                taxSummary = summary
            )
            return Result.success(reconciled)
        }

        return Result.success(localBill)
    }

    private fun loadCompressedJpeg(imageUri: Uri): ByteArray? {
        val ctx = context ?: return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > 1600 || bounds.outHeight / sampleSize > 2200) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = ctx.contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val maxDim = 1600f
            val scale = minOf(1f, maxDim / maxOf(bitmap.width, bitmap.height).toFloat())
            val finalBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt().coerceAtLeast(1),
                    (bitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                ).also { if (it != bitmap) bitmap.recycle() }
            } else {
                bitmap
            }

            val out = ByteArrayOutputStream()
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            finalBitmap.recycle()
            out.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    fun parseHeuristically(text: String): Bill {
        val rawLines = text.lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
        val billId = UUID.randomUUID().toString()

        val detectedGstin = extractGstin(rawLines, text)
        val detectedDate = extractInvoiceDate(text)
        val detectedInvoiceNo = extractInvoiceNumber(text)
        val storeName = extractStoreName(rawLines)
        val taxSummary = extractTaxSummary(rawLines)
        val expectedItemCount = extractDeclaredItemCount(rawLines)
        val boundaries = findItemBoundaries(rawLines)

        var extractedItems = extractItemsFromSection(
            lines = rawLines,
            startIdx = boundaries.startIdx,
            endIdx = boundaries.endIdx,
            hasHsnColumn = boundaries.hasHsnColumn,
            billId = billId
        )

        // Trim any stray footer rows if explicit No. of Items was declared on the receipt
        if (expectedItemCount != null && expectedItemCount in 1 until extractedItems.size) {
            val filtered = extractedItems.filterNot { looksLikeSummaryArtifact(it) }
            extractedItems = if (filtered.size >= expectedItemCount) {
                filtered.take(expectedItemCount)
            } else {
                filtered
            }
        } else {
            extractedItems = extractedItems.filterNot { looksLikeSummaryArtifact(it) }
        }

        val detectedTotal = extractGrandTotal(rawLines, extractedItems, taxSummary.totalTax)

        val initialBill = Bill(
            id = billId,
            gstin = detectedGstin,
            storeName = storeName,
            invoiceNumber = detectedInvoiceNo,
            invoiceDate = detectedDate,
            totalTax = taxSummary.totalTax,
            grandTotal = detectedTotal,
            items = extractedItems,
            overallStatus = VerificationStatus.NEEDS_REVIEW
        )

        return reconcileBillMathAndTaxes(initialBill, taxSummary)
    }

    private fun extractDeclaredItemCount(lines: List<String>): Int? {
        val countRegex = Regex("(?i)(?:no\\.?\\s*of\\.?\\s*items|total\\s*items)\\s*[:\\-]?\\s*([0-9]+)(?:\\.0+)?")
        for (line in lines.asReversed()) {
            countRegex.find(line)?.let {
                val count = it.groupValues[1].toIntOrNull()
                if (count != null && count in 1..200) return count
            }
        }
        return null
    }

    private fun looksLikeSummaryArtifact(item: BillItem): Boolean {
        val u = item.name.uppercase()
        val artifactWords = listOf(
            "SUBTOTAL", "SUB TOTAL", "SAB TOTAL", "ROUNDOFF", "ROUND OFF", "ROUMD",
            "GRAND TOTAL", "BASE AMT", "PAYMENT", "BHIM", "NO.OF.ITEMS", "THANK",
            "DISCOUNT", "CGST", "SGST", "IGST", "GST5", "GST%"
        )
        return artifactWords.any { u.contains(it) }
    }

    private fun extractGstin(lines: List<String>, fullText: String): String? {
        val direct = gstinRegex.matcher(fullText.uppercase())
        if (direct.find()) return direct.group(1)

        for (line in lines) {
            if (line.contains("GST", ignoreCase = true) || line.contains("TIN", ignoreCase = true)) {
                val compact = line.uppercase().replace(Regex("[^A-Z0-9]"), "")
                val m = gstinRegex.matcher(compact)
                if (m.find()) return m.group(1)
            }
        }
        return null
    }

    private fun extractInvoiceDate(text: String): String? {
        dateRegexIso.matcher(text).let { m ->
            if (m.find()) return convertToStandardDate(m.group(1)?.replace('/', '-'))
        }
        dateRegexDmy.matcher(text).let { m ->
            if (m.find()) return convertToStandardDate(m.group(1))
        }
        dateRegexNamed.matcher(text).let { m ->
            if (m.find()) return convertToStandardDate(m.group(1))
        }
        return null
    }

    private fun extractInvoiceNumber(text: String): String? {
        val m = invoiceNoRegex.matcher(text)
        while (m.find()) {
            val candidate = m.group(1)?.trim()
            if (candidate != null &&
                candidate.length >= 2 &&
                candidate.any { it.isDigit() } &&
                !candidate.equals("date", ignoreCase = true)
            ) {
                return candidate
            }
        }
        val billHashRegex = Regex("(?i)bill[#:]*\\s*([A-Za-z0-9\\-/]+)")
        billHashRegex.findAll(text).forEach { match ->
            val candidate = match.groupValues[1]
            if (candidate.any { it.isDigit() } && candidate.length >= 2) {
                return candidate
            }
        }
        return null
    }

    private fun extractStoreName(lines: List<String>): String? {
        val nonStoreKeywords = listOf(
            "TAX INVOICE", "INVOICE", "CASH MEMO", "RETAIL INVOICE", "BILL OF SUPPLY",
            "ORIGINAL", "DUPLICATE", "GSTIN", "G.S.T.", "PHONE", "TEL:", "MOB:", "MOBILE",
            "GROUND FLOOR", "FIRST FLOOR", "FLOOR", "BLOCK", "VILLAGE", "ROAD", "STREET",
            "CROSS", "MAIN", "SECTOR", "NAGAR", "COLONY", "PIN:", "EMAIL:", "FSSAI", "CIN:",
            "SQUARE", "SOUARE", "PLAZA", "COMPLEX"
        )
        for (i in 0 until minOf(lines.size, 6)) {
            val line = lines[i]
            val upper = line.uppercase()
            val hasPincode = Regex("\\b\\d{6}\\b").containsMatchIn(line)
            val mostlyNumbers = line.count { it.isDigit() } > line.count { it.isLetter() }
            if (line.length in 3..65 &&
                !hasPincode &&
                !mostlyNumbers &&
                line.any { it.isLetter() } &&
                nonStoreKeywords.none { upper.contains(it) }
            ) {
                return line.replace(Regex("(?i)\\s*(?:pvt\\.?\\s*ltd\\.?|ltd\\.?).*"), " Pvt Ltd").trim()
            }
        }
        return lines.firstOrNull { it.length > 2 && it.any { ch -> ch.isLetter() } }?.take(45)
    }

    private data class ItemBoundaries(
        val startIdx: Int,
        val endIdx: Int,
        val hasHsnColumn: Boolean
    )

    private fun findItemBoundaries(lines: List<String>): ItemBoundaries {
        var startIdx = -1
        var hasHsnColumn = false

        val tableHeaderWords = listOf("DESCRIPTION", "PARTICULARS", "ITEM NAME", "PRODUCT", "GOODS")
        val columnWords = listOf("QTY", "RATE", "PRICE", "AMT", "AMOUNT", "TOTAL", "HSN", "TAX%")

        for (i in lines.indices) {
            val upper = lines[i].uppercase()
            if (upper.contains("NO.OF.ITEMS") || upper.contains("NO. OF ITEMS") || upper.contains("TOTAL ITEMS")) {
                continue
            }
            val isTableHeader = tableHeaderWords.any { upper.contains(it) } ||
                (upper.contains("ITEM") && columnWords.any { upper.contains(it) }) ||
                columnWords.count { upper.contains(it) } >= 3

            if (isTableHeader) {
                if (upper.contains("HSN")) hasHsnColumn = true
                startIdx = i + 1
                if (startIdx < lines.size) {
                    val nextUpper = lines[startIdx].uppercase()
                    if (nextUpper.contains("HSN")) hasHsnColumn = true
                    if (columnWords.count { nextUpper.contains(it) } >= 2 ||
                        (nextUpper.contains("QTY") && (nextUpper.contains("RATE") || nextUpper.contains("AMT") || nextUpper.contains("TOTAL")))
                    ) {
                        startIdx++
                    }
                }
                break
            }
        }

        if (startIdx == -1) {
            var lastMetaIdx = 0
            val searchLimit = minOf(lines.size, maxOf(6, lines.size / 2))
            for (i in 0 until searchLimit) {
                val upper = lines[i].uppercase()
                if (upper.startsWith("BILL#") || upper.startsWith("BILL NO") ||
                    upper.startsWith("INV") || upper.startsWith("MOBILE") ||
                    upper.startsWith("MOB:") || upper.startsWith("TO:") ||
                    upper.startsWith("CASHIER") || upper.contains("GSTIN") ||
                    upper.contains("G.S.T.") ||
                    lines[i].all { it == '-' || it == '=' || it == '*' || it == ' ' }
                ) {
                    lastMetaIdx = i + 1
                }
            }
            startIdx = lastMetaIdx
        }

        var endIdx = lines.size
        val footerExactOrPrefix = listOf(
            "SUB TOTAL", "SUBTOTAL", "SUB-TOTAL", "SAB TOTAL", "SU8 TOTAL", "SU8TOTAL",
            "ROUNDOFF", "ROUND OFF", "ROUNDOF", "ROUMD", "R.OFF",
            "GRAND TOTAL", "TOTAL AMOUNT", "NET PAYABLE", "NET AMOUNT",
            "AMOUNT PAYABLE", "TAX SUMMARY", "GST%", "GST SUMMARY", "BASE AMT",
            "PAYMENT SUMMARY", "BHIM UPI", "PAID BY", "NO. OF ITEMS", "NO.OF.ITEMS",
            "NO OF ITEMS", "TOTAL QTY", "THANK YOU", "THANKYOU", "E.&O.E",
            "AMOUNT IN WORDS", "CGST", "SGST", "IGST", "TOTAL TAX"
        )

        for (i in startIdx until lines.size) {
            val upper = lines[i].uppercase()
            val isFooterMatch = footerExactOrPrefix.any { trigger ->
                upper.startsWith(trigger) || upper.contains(" $trigger") || upper.contains("$trigger:")
            } || Regex("^(?i)(?:total|discount)\\s*[:\\-]?\\s*[₹Rs.\\s0-9,-]+$").matches(lines[i]) ||
                Regex("^(?i)[g6c]st\\s*[0-9s]{1,2}\\s*%?\\s+[0-9,]+\\.[0-9]{1,2}").containsMatchIn(lines[i])

            if (isFooterMatch) {
                endIdx = i
                break
            }
        }

        if (startIdx >= endIdx) {
            startIdx = minOf(3, lines.size)
            endIdx = lines.size
        }

        return ItemBoundaries(startIdx, endIdx, hasHsnColumn)
    }

    private fun extractItemsFromSection(
        lines: List<String>,
        startIdx: Int,
        endIdx: Int,
        hasHsnColumn: Boolean,
        billId: String
    ): List<BillItem> {
        val items = mutableListOf<BillItem>()
        var i = startIdx

        while (i < endIdx) {
            val line = lines[i].trim()
            if (line.length < 2 || line.all { !it.isLetterOrDigit() } || isMetadataOrNoise(line)) {
                i++
                continue
            }

            val lineWithoutPackUnits = line.replace(packUnitRegex, " ")
            val numsOnCurrentLine = extractNumericTokens(lineWithoutPackUnits)

            // 2-line POS format: Line i is description, Line i+1 has numeric columns
            if (i + 1 < endIdx && (numsOnCurrentLine.isEmpty() || (line.count { it.isLetter() } >= 3 && numsOnCurrentLine.size <= 1))) {
                val nextLine = lines[i + 1].trim()
                val nextLineTokens = extractNumericTokens(nextLine)
                val nextLineHasMostlyNumbers = nextLine.count { it.isDigit() } >= nextLine.count { it.isLetter() }
                if (nextLineTokens.size >= 2 && nextLineHasMostlyNumbers && !isMetadataOrNoise(nextLine)) {
                    val itemName = cleanItemName(line)
                    if (itemName.isNotBlank() && itemName.any { it.isLetter() }) {
                        val parsed = parseItemTokens(nextLineTokens, nextLine, hasHsnColumn)
                        if (parsed != null && parsed.lineTotal > 0.0) {
                            items.add(
                                BillItem(
                                    id = UUID.randomUUID().toString(),
                                    billId = billId,
                                    name = itemName,
                                    quantity = parsed.quantity,
                                    unitPrice = parsed.unitPrice,
                                    taxableValue = parsed.taxableValue,
                                    gstRateCharged = parsed.gstRateCharged,
                                    cgst = null,
                                    sgst = null,
                                    igst = null,
                                    lineTotal = parsed.lineTotal,
                                    hsnCode = parsed.hsnCode
                                )
                            )
                            i += 2
                            continue
                        }
                    }
                }
            }

            // Single-line item format
            if (numsOnCurrentLine.isNotEmpty() && !line.startsWith("---")) {
                val lineWithoutSrNo = lineWithoutPackUnits.replace(Regex("^\\d{1,2}[.\\)]?\\s+(?=[A-Za-z])"), "")
                val singleTokens = extractNumericTokens(lineWithoutSrNo)
                val rawNamePart = lineWithoutSrNo.replace(Regex("(?i)(?:₹|rs\\.?|inr)?\\s*[0-9,]+(?:\\.[0-9]{1,3})?%?"), " ")
                val itemName = cleanItemName(rawNamePart)
                val displayName = buildDisplayNameFromSingleLine(line)

                if (itemName.isNotBlank() && itemName.any { it.isLetter() } && singleTokens.isNotEmpty()) {
                    val parsed = parseItemTokens(singleTokens, line, hasHsnColumn)
                    if (parsed != null && parsed.lineTotal > 0.0) {
                        items.add(
                            BillItem(
                                id = UUID.randomUUID().toString(),
                                billId = billId,
                                name = if (displayName.isNotBlank()) displayName else itemName,
                                quantity = parsed.quantity,
                                unitPrice = parsed.unitPrice,
                                taxableValue = parsed.taxableValue,
                                gstRateCharged = parsed.gstRateCharged,
                                cgst = null,
                                sgst = null,
                                igst = null,
                                lineTotal = parsed.lineTotal,
                                hsnCode = parsed.hsnCode
                            )
                        )
                    }
                }
            }

            i++
        }

        return items
    }

    private data class NumToken(
        val raw: String,
        val value: Double,
        val hasDecimal: Boolean,
        val hasPercent: Boolean
    )

    private fun extractNumericTokens(input: String): List<NumToken> {
        val cleaned = input.replace(Regex("(?i)(?:₹|rs\\.?|inr)"), " ")
        val regex = Regex("(?<![A-Za-z0-9.])([0-9,]+(?:\\.[0-9]{1,3})?)(%?)(?![A-Za-z0-9.])")
        return regex.findAll(cleaned).mapNotNull { match ->
            val rawNum = match.groupValues[1]
            val value = rawNum.replace(",", "").toDoubleOrNull() ?: return@mapNotNull null
            if (value >= 100000.0 && rawNum.length >= 6 && !rawNum.contains(".")) {
                return@mapNotNull null
            }
            if (value >= 1000000.0) return@mapNotNull null
            NumToken(
                raw = rawNum,
                value = value,
                hasDecimal = rawNum.contains('.'),
                hasPercent = match.groupValues[2] == "%"
            )
        }.toList()
    }

    private fun buildDisplayNameFromSingleLine(originalLine: String): String {
        val noSr = originalLine.replace(Regex("^\\d{1,2}[.\\)]?\\s+(?=[A-Za-z])"), "")
        val withoutUnits = noSr.replace(packUnitRegex) { m -> " ".repeat(m.value.length) }
        val firstNumIdx = Regex("[0-9]+(?:\\.[0-9]{1,3})?").find(withoutUnits)?.range?.first
        val candidate = if (firstNumIdx != null && firstNumIdx >= 2) {
            noSr.substring(0, firstNumIdx)
        } else {
            noSr
        }
        return cleanItemName(candidate)
    }

    private data class ParsedItemValues(
        val hsnCode: String?,
        val quantity: Double,
        val unitPrice: Double,
        val taxableValue: Double,
        val gstRateCharged: Double?,
        val lineTotal: Double
    )

    private fun parseItemTokens(
        tokens: List<NumToken>,
        rawLine: String,
        hasHsnColumn: Boolean
    ): ParsedItemValues? {
        if (tokens.isEmpty()) return null

        var hsn: String? = null
        var remaining = tokens

        val first = tokens.first()
        val isPotentialHsn = !first.hasDecimal &&
            !first.hasPercent &&
            first.raw.replace(",", "").length in listOf(4, 6, 8) &&
            tokens.size >= 2

        if (isPotentialHsn) {
            val rest = tokens.drop(1)
            val mathMatchesAfterDrop = rest.size >= 3 &&
                abs(rest[0].value * rest[1].value - rest.last().value) <= maxOf(1.5, rest.last().value * 0.05)

            if (hasHsnColumn || mathMatchesAfterDrop || rest.size >= 3) {
                hsn = first.raw.replace(",", "").padStart(4, '0')
                remaining = rest
            }
        }

        if (remaining.isEmpty()) return null

        val explicitPercentToken = remaining.find { it.hasPercent }
        val gstPercentRegex = Regex("(?i)([0-9]+(?:\\.[0-9]+)?)\\s*%")
        val regexPercent = gstPercentRegex.find(rawLine)?.groupValues?.get(1)?.toDoubleOrNull()
        val explicitRate = explicitPercentToken?.value ?: regexPercent

        val numericVals = remaining.filterNot { it.hasPercent }.map { it.value }
        if (numericVals.isEmpty()) return null

        return when (numericVals.size) {
            1 -> {
                val total = numericVals[0]
                ParsedItemValues(hsn, 1.0, total, total, explicitRate, total)
            }
            2 -> {
                val a = numericVals[0]
                val b = numericVals[1]
                if (a in 0.01..50.0 && !tokens.first().hasDecimal && b >= a) {
                    ParsedItemValues(hsn, a, b / a, b, explicitRate, b)
                } else {
                    ParsedItemValues(hsn, 1.0, a, b, explicitRate, b)
                }
            }
            3 -> {
                val qty = numericVals[0].takeIf { it > 0.0 } ?: 1.0
                val rate = numericVals[1]
                val total = numericVals[2]
                val inferredUnitPrice = if (rate > 0.0) rate else total / qty
                ParsedItemValues(hsn, qty, inferredUnitPrice, total, explicitRate, total)
            }
            else -> {
                // 4+ columns: e.g. Qty (0.112), Rate (470.00), Tax% (5.00), Total (52.64)
                val qty = numericVals[0].takeIf { it > 0.0 } ?: 1.0
                val rate = numericVals[1]
                val total = numericVals.last()
                val recoveredTax = recoverTaxRateColumn(numericVals[2])
                ParsedItemValues(hsn, qty, rate, total, recoveredTax ?: explicitRate, total)
            }
        }
    }

    private fun recoverTaxRateColumn(rawColValue: Double): Double? {
        if (rawColValue in listOf(0.0, 2.5, 5.0, 9.0, 12.0, 18.0, 28.0, 40.0)) {
            return rawColValue
        }
        // OCR missed decimal dot: 500 -> 5.0, 1800 -> 18.0, 1200 -> 12.0
        val div100 = rawColValue / 100.0
        if (div100 in listOf(5.0, 12.0, 18.0, 28.0, 40.0)) {
            return div100
        }
        // OCR smudged fractional digit under shadow: 5.08 -> 5.0, 18.01 -> 18.0
        val nearest = standardGstSlabs.minByOrNull { abs(it - rawColValue) } ?: return null
        return if (abs(nearest - rawColValue) <= 0.35) nearest else null
    }

    private fun cleanItemName(name: String): String {
        return name
            .replace(Regex("^[0-9]{1,2}[.\\)]\\s*"), "")
            .replace(Regex("[|_~`]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', ':', '.')
    }

    private fun isMetadataOrNoise(line: String): Boolean {
        val upper = line.uppercase()
        val noiseKeywords = listOf(
            "MOB:", "MOBILE", "PHONE", "EMAIL:", "GSTIN", "G.S.T.", "BILL#", "BILL NO",
            "INVOICE NO", "DATE:", "TIME:", "PIN:", "PINCODE", "FSSAI", "CIN:", "PAN:",
            "SUB TOTAL", "SUBTOTAL", "SAB TOTAL", "GRAND TOTAL", "ROUNDOFF", "ROUND OFF",
            "CASHIER", "BHIM UPI", "PAYMENT SUMMARY", "THANK YOU", "VISIT AGAIN",
            "FEEDBACK", "TERMS", "SUBJECT TO", "JURISDICTION", "CUSTOMER CARE",
            "ROAD,", "STREET,", "GROUND FLOOR", "FIRST FLOOR"
        )
        return noiseKeywords.any { upper.contains(it) } ||
            Regex("\\b\\d{10}\\b").containsMatchIn(line) ||
            Regex("^\\d{6}$").matches(line.trim())
    }

    private fun extractGrandTotal(lines: List<String>, items: List<BillItem>, tax: Double?): Double? {
        val grandTotalRegex = Regex("(?i)(?:grand\\s*total|net\\s*payable|amount\\s*payable|total\\s*payable|net\\s*amount|bill\\s*amount)[^0-9]*([0-9,]+(?:\\.[0-9]{1,2})?)")
        val totalRegex = Regex("(?i)(?:^|\\s)total[^0-9a-z]*([0-9,]+(?:\\.[0-9]{1,2})?)")
        val paymentRegex = Regex("(?i)(?:bhim\\s*upi|gpay|phonepe|paytm|upi|paid\\s*by|cash|card)[^0-9]*([0-9,]+(?:\\.[0-9]{1,2})?)")

        for (line in lines.asReversed()) {
            grandTotalRegex.find(line)?.let {
                val amt = it.groupValues[1].replace(",", "").toDoubleOrNull()
                if (amt != null && amt in 1.0..999999.0) return amt
            }
        }

        for (line in lines.asReversed()) {
            paymentRegex.find(line)?.let {
                val amt = it.groupValues[1].replace(",", "").toDoubleOrNull()
                if (amt != null && amt in 1.0..999999.0) return amt
            }
        }

        for (line in lines.asReversed()) {
            if (line.contains("item", ignoreCase = true) || line.contains("qty", ignoreCase = true) || line.contains("sub", ignoreCase = true)) continue
            totalRegex.find(line)?.let {
                val amt = it.groupValues[1].replace(",", "").toDoubleOrNull()
                if (amt != null && amt in 1.0..999999.0) return amt
            }
        }

        if (items.isNotEmpty()) {
            val sum = items.sumOf { it.lineTotal }
            if (sum > 0.0) return sum + (tax ?: 0.0)
        }

        return null
    }

    private data class TaxTableRow(
        val ratePct: Double?,
        val baseAmt: Double,
        val taxSum: Double
    )

    data class TaxSummary(
        val totalTax: Double?,
        val explicitSingleRatePercent: Double?,
        val totalBaseAmt: Double?
    )

    fun extractTaxSummary(lines: List<String>): TaxSummary {
        var totalTaxFromLabels = 0.0
        var foundLabeledTax = false
        var explicitRatePercent = 0.0
        var foundRatePercent = false
        var explicitTotalTax: Double? = null

        val tableRows = mutableListOf<TaxTableRow>()
        var insideTaxTable = false
        var tableExpectsCgstAndSgst = false

        val cgstRegex = Regex("(?i)cgst(?:\\s*@?\\s*([0-9]+(?:\\.[0-9]+)?)\\s*%)?[^0-9]*([0-9,]+(?:\\.[0-9]{1,2})?)")
        val sgstRegex = Regex("(?i)sgst(?:\\s*@?\\s*([0-9]+(?:\\.[0-9]+)?)\\s*%)?[^0-9]*([0-9,]+(?:\\.[0-9]{1,2})?)")
        val igstRegex = Regex("(?i)igst(?:\\s*@?\\s*([0-9]+(?:\\.[0-9]+)?)\\s*%)?[^0-9]*([0-9,]+(?:\\.[0-9]{1,2})?)")
        val gstTableRowRegex = Regex("(?i)[g6c]st\\s*([0-9s]{1,2}(?:\\.[0-9]+)?)\\s*%?\\s+([0-9,]+(?:\\.[0-9]{1,2})?)\\s+([0-9,]+(?:\\.[0-9]{1,2})?)(?:\\s+([0-9,]+(?:\\.[0-9]{1,2})?))?")
        val bareThreeColTaxRowRegex = Regex("^\\s*([0-9,]+\\.[0-9]{1,2})\\s+([0-9,]+\\.[0-9]{1,2})\\s+([0-9,]+\\.[0-9]{1,2})\\s*$")
        val bareTwoColTaxRowRegex = Regex("^\\s*([0-9,]+\\.[0-9]{1,2})\\s+([0-9,]+\\.[0-9]{1,2})\\s*$")
        val totalTaxRegex = Regex("(?i)(?:total\\s*tax|tax\\s*amount|gst\\s*amount|total\\s*gst)[^0-9]*([0-9,]+(?:\\.[0-9]{1,2})?)")

        for (line in lines) {
            val upper = line.uppercase()
            if ((upper.contains("CGST") && upper.contains("SGST")) || upper.contains("BASE AMT")) {
                insideTaxTable = true
                if (upper.contains("CGST") && upper.contains("SGST")) {
                    tableExpectsCgstAndSgst = true
                }
            } else if (upper.contains("PAYMENT SUMMARY") || upper.contains("BHIM") || upper.contains("THANK YOU")) {
                insideTaxTable = false
            }

            // 1. Slab table row e.g. "GST5 476.67 11.91 11.91" (or OCR "6ST5 476.67 11.91 11.91" or "GSTS 476.67 11.91")
            gstTableRowRegex.find(line)?.let { match ->
                val rawRateStr = match.groupValues[1].replace('s', '5', ignoreCase = true)
                val pct = rawRateStr.toDoubleOrNull()
                val base = match.groupValues[2].replace(",", "").toDoubleOrNull() ?: 0.0
                val col2 = match.groupValues[3].replace(",", "").toDoubleOrNull() ?: 0.0
                val col3 = match.groupValues[4].replace(",", "").toDoubleOrNull()

                if (base > 0.0 && col2 > 0.0) {
                    val rowTax = if (col3 != null && col3 > 0.0) {
                        col2 + col3
                    } else if (pct != null && abs(col2 * 2.0 - base * (pct / 100.0)) <= maxOf(1.0, base * 0.01)) {
                        // Shadow obscured second half of CGST+SGST: both halves equal col2!
                        col2 * 2.0
                    } else {
                        col2
                    }
                    tableRows.add(TaxTableRow(pct, base, rowTax))
                }
            } ?: run {
                // 2. Unlabelled row inside GST summary table (e.g. "476.67 11.91 11.91" or shadow-clipped "476.67 11.91")
                if (insideTaxTable) {
                    val m3 = bareThreeColTaxRowRegex.find(line)
                    val m2 = if (m3 == null && tableExpectsCgstAndSgst) bareTwoColTaxRowRegex.find(line) else null
                    if (m3 != null) {
                        val base = m3.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0
                        val cgst = m3.groupValues[2].replace(",", "").toDoubleOrNull() ?: 0.0
                        val sgst = m3.groupValues[3].replace(",", "").toDoubleOrNull() ?: 0.0
                        if (base > 0.0 && (cgst > 0.0 || sgst > 0.0) && cgst < base && sgst < base) {
                            val duplicateOfPrior = tableRows.any { abs(it.baseAmt - base) < 0.05 && abs(it.taxSum - (cgst + sgst)) < 0.05 }
                            if (!duplicateOfPrior) {
                                tableRows.add(TaxTableRow(null, base, cgst + sgst))
                            }
                        }
                    } else if (m2 != null) {
                        val base = m2.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0
                        val half = m2.groupValues[2].replace(",", "").toDoubleOrNull() ?: 0.0
                        if (base > 0.0 && half in 0.01..(base * 0.25)) {
                            val expectedTax = half * 2.0
                            val duplicateOfPrior = tableRows.any { abs(it.baseAmt - base) < 0.05 && abs(it.taxSum - expectedTax) < 0.1 }
                            if (!duplicateOfPrior) {
                                tableRows.add(TaxTableRow(null, base, expectedTax))
                            }
                        }
                    }
                }
            }

            totalTaxRegex.find(line)?.let {
                val amt = it.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0
                if (amt in 0.01..50000.0) explicitTotalTax = amt
            }

            if (!insideTaxTable || !upper.contains("SGST")) {
                cgstRegex.find(line)?.let {
                    val pct = it.groupValues[1].toDoubleOrNull()
                    val amt = it.groupValues[2].replace(",", "").toDoubleOrNull() ?: 0.0
                    if (pct != null && pct in 0.1..20.0) {
                        explicitRatePercent += pct
                        foundRatePercent = true
                    }
                    if (amt in 0.01..50000.0 && !upper.contains("GST%")) {
                        totalTaxFromLabels += amt
                        foundLabeledTax = true
                    }
                }
            }

            if (!insideTaxTable || !upper.contains("CGST")) {
                sgstRegex.find(line)?.let {
                    val pct = it.groupValues[1].toDoubleOrNull()
                    val amt = it.groupValues[2].replace(",", "").toDoubleOrNull() ?: 0.0
                    if (pct != null && pct in 0.1..20.0) {
                        explicitRatePercent += pct
                        foundRatePercent = true
                    }
                    if (amt in 0.01..50000.0 && !upper.contains("GST%")) {
                        totalTaxFromLabels += amt
                        foundLabeledTax = true
                    }
                }
            }

            igstRegex.find(line)?.let {
                val pct = it.groupValues[1].toDoubleOrNull()
                val amt = it.groupValues[2].replace(",", "").toDoubleOrNull() ?: 0.0
                if (pct != null && pct in 0.1..40.0) {
                    explicitRatePercent = pct
                    foundRatePercent = true
                }
                if (amt in 0.01..50000.0) {
                    totalTaxFromLabels += amt
                    foundLabeledTax = true
                }
            }
        }

        // Deduplicate repeating total summary row when it equals the sum of preceding slab rows
        val distinctTableTax = if (tableRows.isNotEmpty()) {
            tableRows.sumOf { it.taxSum }
        } else 0.0
        val distinctBase = if (tableRows.isNotEmpty()) tableRows.sumOf { it.baseAmt } else null

        val resolvedTax = explicitTotalTax
            ?: (if (distinctTableTax > 0.0) distinctTableTax else null)
            ?: (if (foundLabeledTax && totalTaxFromLabels > 0.0) totalTaxFromLabels else null)

        val singleTableRate = if (tableRows.size == 1) tableRows.first().ratePct else null
        val resolvedRate = when {
            foundRatePercent && explicitRatePercent in 0.1..40.0 -> explicitRatePercent
            singleTableRate != null && singleTableRate in 0.1..40.0 -> singleTableRate
            else -> null
        }

        return TaxSummary(resolvedTax, resolvedRate, distinctBase)
    }

    /**
     * Reconciles pre-tax taxableValue vs tax-inclusive lineTotal without forcing a flat
     * percentage across mixed-slab Indian bills!
     * - Preserves every item's inline Tax% where printed.
     * - If only 1+ items missed an inline rate due to shadow, solves residual tax mathematically.
     * - If ALL items missed inline rates on a mixed bill, preserves null so CheckGstRateUseCase
     *   validates each item against its own category GST slab and compares total GST sum.
     */
    private fun reconcileBillMathAndTaxes(bill: Bill, taxSummary: TaxSummary): Bill {
        if (bill.items.isEmpty()) return bill

        val itemsSum = bill.items.sumOf { it.lineTotal }
        val totalTax = bill.totalTax ?: taxSummary.totalTax ?: 0.0
        val grandTotal = bill.grandTotal ?: (itemsSum + if (totalTax > 0.0 && bill.items.all { it.gstRateCharged == null }) totalTax else 0.0)

        val isTaxExclusiveBill = totalTax > 0.0 &&
            grandTotal > itemsSum &&
            abs((itemsSum + totalTax) - grandTotal) <= maxOf(5.0, grandTotal * 0.03)

        val ratedItems = bill.items.filter { it.gstRateCharged != null }
        val unratedItems = bill.items.filter { it.gstRateCharged == null }

        // Residual tax inference for partial-shadow receipts (e.g., 3 items rated 5%, 1 shadowed)
        val residualRate: Double? = if (unratedItems.isNotEmpty() && ratedItems.isNotEmpty() && totalTax > 0.0) {
            val explainedTax = ratedItems.sumOf { item ->
                val r = item.gstRateCharged ?: 0.0
                if (isTaxExclusiveBill) item.lineTotal * (r / 100.0)
                else item.lineTotal * r / (100.0 + r)
            }
            val remainingTax = (totalTax - explainedTax).coerceAtLeast(0.0)
            val remainingSum = unratedItems.sumOf { it.lineTotal }
            if (remainingSum > 0.0 && remainingTax > 0.0) {
                val remainingBase = if (isTaxExclusiveBill) remainingSum else (remainingSum - remainingTax).coerceAtLeast(1.0)
                snapToNearestGstSlab((remainingTax / remainingBase) * 100.0)
            } else {
                // If explicit single-slab bill rate exists (e.g. GST5 row matches entire base), use it
                taxSummary.explicitSingleRatePercent
            }
        } else if (unratedItems.size == bill.items.size && taxSummary.explicitSingleRatePercent != null) {
            // Bill explicitly declares a single uniform GST slab at bottom (e.g. GST5 covering whole bill)
            taxSummary.explicitSingleRatePercent
        } else {
            // Mixed-slab receipt without inline Tax%: leave null so CheckGstRateUseCase checks per-item slabs!
            null
        }

        val updatedItems = bill.items.map { item ->
            val resolvedRate = item.gstRateCharged ?: residualRate
            if (resolvedRate != null) {
                if (isTaxExclusiveBill && item.gstRateCharged == null) {
                    val taxable = if (item.taxableValue > 0.0) item.taxableValue else item.lineTotal
                    val inclusiveTotal = taxable * (1.0 + resolvedRate / 100.0)
                    item.copy(
                        taxableValue = taxable,
                        gstRateCharged = resolvedRate,
                        lineTotal = inclusiveTotal
                    )
                } else {
                    val inclusive = item.lineTotal
                    val computedBase = if (resolvedRate > 0.0 && abs(item.taxableValue - inclusive) < 0.02) {
                        inclusive / (1.0 + resolvedRate / 100.0)
                    } else {
                        item.taxableValue
                    }
                    item.copy(
                        taxableValue = computedBase,
                        gstRateCharged = resolvedRate
                    )
                }
            } else {
                // Tax rate not printed per item; keep pre-tax / lineTotal cleanly without inventing 0.0%
                item
            }
        }

        val resolvedTotalTax = bill.totalTax ?: taxSummary.totalTax ?: run {
            val taxFromItems = updatedItems.sumOf { (it.lineTotal - it.taxableValue).coerceAtLeast(0.0) }
            if (taxFromItems > 0.0) taxFromItems else null
        }

        return bill.copy(
            items = updatedItems,
            totalTax = resolvedTotalTax,
            grandTotal = bill.grandTotal ?: grandTotal
        )
    }

    private fun snapToNearestGstSlab(rawPct: Double): Double {
        val nearest = standardGstSlabs.minByOrNull { abs(it - rawPct) } ?: rawPct
        return if (abs(nearest - rawPct) <= 1.2) nearest else String.format(Locale.US, "%.1f", rawPct).toDouble()
    }

    private fun mapStrictJsonToBill(json: StrictBillJson, fallback: Bill): Bill {
        val billId = fallback.id
        val items = json.items.map { itemJson ->
            val qty = if (itemJson.quantity > 0.0) itemJson.quantity else 1.0
            val taxable = if (itemJson.taxable_value > 0.0) itemJson.taxable_value else itemJson.unit_price * qty
            val total = if (itemJson.line_total > 0.0) itemJson.line_total else taxable
            val derivedRate = itemJson.gst_rate_charged ?: run {
                val taxAmt = (itemJson.cgst ?: 0.0) + (itemJson.sgst ?: 0.0) + (itemJson.igst ?: 0.0)
                if (taxAmt > 0.0 && taxable > 0.0) snapToNearestGstSlab((taxAmt / taxable) * 100.0) else null
            }
            BillItem(
                id = UUID.randomUUID().toString(),
                billId = billId,
                name = itemJson.name.trim(),
                quantity = qty,
                unitPrice = if (itemJson.unit_price > 0.0) itemJson.unit_price else taxable / qty,
                taxableValue = taxable,
                gstRateCharged = derivedRate,
                cgst = itemJson.cgst,
                sgst = itemJson.sgst,
                igst = itemJson.igst,
                lineTotal = total,
                hsnCode = itemJson.hsn_code?.trim()?.takeIf { it.isNotBlank() }
            )
        }

        return Bill(
            id = billId,
            gstin = json.gstin ?: fallback.gstin,
            storeName = json.store_name ?: fallback.storeName,
            invoiceNumber = json.invoice_number ?: fallback.invoiceNumber,
            invoiceDate = json.invoice_date ?: fallback.invoiceDate,
            totalTax = json.total_tax ?: fallback.totalTax,
            grandTotal = json.grand_total ?: fallback.grandTotal,
            items = items,
            overallStatus = VerificationStatus.NEEDS_REVIEW
        )
    }

    private fun convertToStandardDate(dateStr: String?): String? {
        if (dateStr == null) return null
        val formats = listOf(
            "dd-MM-yyyy", "dd/MM/yyyy", "dd.MM.yyyy", "yyyy-MM-dd",
            "d-M-yyyy", "d/M/yyyy", "dd-MM-yy", "dd/MM/yy",
            "dd-MMM-yyyy", "dd MMM yyyy", "dd-MMM-yy", "dd MMM yy"
        )
        for (fmt in formats) {
            try {
                val parser = SimpleDateFormat(fmt, Locale.US)
                parser.isLenient = false
                val parsed = parser.parse(dateStr.trim())
                if (parsed != null) {
                    val out = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    return out.format(parsed)
                }
            } catch (_: Exception) {}
        }
        return dateStr
    }
}
