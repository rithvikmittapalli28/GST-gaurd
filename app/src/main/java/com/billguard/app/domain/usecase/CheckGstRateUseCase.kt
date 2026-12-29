package com.billguard.app.domain.usecase

import com.billguard.app.domain.model.*
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

class CheckGstRateUseCase @Inject constructor() {

    operator fun invoke(
        bill: Bill,
        gstinValidation: GstinValidationResult,
        classifiedItems: List<BillItem>,
        rates: List<RateEntry>
    ): VerificationResult {
        val isComposition = gstinValidation.record?.isCompositionScheme == true
        var totalPossibleOvercharge = 0.0
        val breakdowns = mutableListOf<ItemVerificationBreakdown>()
        val notes = mutableListOf<String>()
        var hasUnderchargedOrMissingTax = false

        if (isComposition) {
            notes.add("Seller is registered under Composition Scheme and cannot charge GST separately.")
        }

        // First resolve expected slab and per-item explicit charged rate
        val prelimBreakdowns = classifiedItems.map { item ->
            val applicableRate = findApplicableRate(item, bill.invoiceDate, rates)
            val chargedRate = item.gstRateCharged ?: deriveChargedRate(item)
            Triple(item, applicableRate, chargedRate)
        }

        // Handle mixed-slab Indian receipts that do NOT print Tax% per line item, only Total GST at bottom:
        // Sum expected per-item tax across each product's specific category/HSN slab and compare with bill.totalTax!
        val unratedItems = prelimBreakdowns.filter { it.third == null }
        val billedTotalTax = bill.totalTax
        var aggregateConfirmed = false
        var aggregateOvercharge = 0.0

        if (!isComposition && unratedItems.size == prelimBreakdowns.size && billedTotalTax != null && prelimBreakdowns.isNotEmpty()) {
            val itemsSum = prelimBreakdowns.sumOf { it.first.lineTotal }
            val grandTotal = bill.grandTotal ?: itemsSum
            val isTaxExclusive = billedTotalTax > 0.0 && grandTotal > itemsSum &&
                abs((itemsSum + billedTotalTax) - grandTotal) <= maxOf(5.0, grandTotal * 0.03)

            val expectedTotalTaxSum = prelimBreakdowns.sumOf { (item, expectedRate, _) ->
                val r = expectedRate ?: 0.0
                if (isTaxExclusive) item.taxableValue * (r / 100.0)
                else if (r > 0.0) item.lineTotal * r / (100.0 + r)
                else 0.0
            }

            val tolerance = maxOf(2.0, expectedTotalTaxSum * 0.04)
            if (abs(billedTotalTax - expectedTotalTaxSum) <= tolerance) {
                aggregateConfirmed = true
            } else if (billedTotalTax > expectedTotalTaxSum + tolerance) {
                aggregateOvercharge = billedTotalTax - expectedTotalTaxSum
                notes.add(
                    "Billed total GST (₹${"%.2f".format(billedTotalTax)}) exceeds expected sum of per-item GST slabs (₹${"%.2f".format(expectedTotalTaxSum)})."
                )
            } else if (expectedTotalTaxSum > tolerance && billedTotalTax + tolerance < expectedTotalTaxSum) {
                hasUnderchargedOrMissingTax = true
                notes.add(
                    "Billed total GST (₹${"%.2f".format(billedTotalTax)}) is lower than expected sum of per-item GST slabs (₹${"%.2f".format(expectedTotalTaxSum)})."
                )
            }
        }

        prelimBreakdowns.forEach { (item, applicableRate, rawChargedRate) ->
            val effectiveChargedRate = rawChargedRate ?: if (aggregateConfirmed) applicableRate else null

            var overcharge = 0.0
            var hasMismatch = false

            if (isComposition && (effectiveChargedRate != null && effectiveChargedRate > 0.0)) {
                hasMismatch = true
                overcharge = item.taxableValue * (effectiveChargedRate / 100.0)
            } else if (applicableRate != null && effectiveChargedRate != null) {
                if (effectiveChargedRate > applicableRate + 0.5) {
                    hasMismatch = true
                    overcharge = item.taxableValue * ((effectiveChargedRate - applicableRate) / 100.0)
                } else if (effectiveChargedRate + 0.5 < applicableRate) {
                    hasMismatch = true
                    hasUnderchargedOrMissingTax = true
                }
            }

            totalPossibleOvercharge += maxOf(0.0, overcharge)

            breakdowns.add(
                ItemVerificationBreakdown(
                    itemId = item.id,
                    itemName = item.name,
                    chargedRate = effectiveChargedRate,
                    expectedRate = applicableRate,
                    taxableValue = item.taxableValue,
                    possibleOvercharge = maxOf(0.0, overcharge),
                    hasMismatch = hasMismatch,
                    hsnCode = item.hsnCode,
                    category = item.category
                )
            )
        }

        totalPossibleOvercharge += aggregateOvercharge

        if (hasUnderchargedOrMissingTax && notes.none { it.contains("per-item GST slabs") }) {
            notes.add("One or more items show a lower or omitted GST percentage compared to the category GST schedule.")
        }

        val sumLineTotals = classifiedItems.sumOf { it.lineTotal }
        val sumTaxableValues = classifiedItems.sumOf { it.taxableValue }
        val grandTotal = bill.grandTotal ?: sumLineTotals
        val calcTolerance = maxOf(2.0, grandTotal * 0.02)
        val totalTax = bill.totalTax ?: 0.0
        val calcConsistent = abs(sumLineTotals - grandTotal) <= calcTolerance ||
            (totalTax > 0.0 && abs((sumLineTotals + totalTax) - grandTotal) <= calcTolerance) ||
            (totalTax > 0.0 && abs((sumTaxableValues + totalTax) - grandTotal) <= calcTolerance)

        val overallStatus = when {
            !gstinValidation.isValidFormat || !gstinValidation.isChecksumValid || gstinValidation.record == null ->
                VerificationStatus.COULD_NOT_VERIFY
            isComposition && classifiedItems.any { (it.gstRateCharged ?: 0.0) > 0.0 } ->
                VerificationStatus.POSSIBLE_RATE_MISMATCH
            breakdowns.any { it.hasMismatch } || aggregateOvercharge > 0.0 || hasUnderchargedOrMissingTax ->
                VerificationStatus.POSSIBLE_RATE_MISMATCH
            !calcConsistent ->
                VerificationStatus.NEEDS_REVIEW
            else ->
                VerificationStatus.NO_ISSUES_FOUND
        }

        return VerificationResult(
            billId = bill.id,
            gstin = bill.gstin,
            overallStatus = overallStatus,
            isGstinValid = gstinValidation.isValidFormat && gstinValidation.isChecksumValid,
            gstinStatus = gstinValidation.record?.status,
            isCompositionScheme = isComposition,
            storeNameMatchScore = gstinValidation.storeNameMatchScore,
            totalPossibleOvercharge = totalPossibleOvercharge,
            calculationConsistent = calcConsistent,
            itemBreakdowns = breakdowns,
            notes = notes
        )
    }

    private fun findApplicableRate(
        item: BillItem,
        invoiceDateStr: String?,
        rates: List<RateEntry>
    ): Double? {
        // Respect already-classified expectedGstRate when ClassifyItemsUseCase disambiguated by item name
        if (item.expectedGstRate != null) {
            return item.expectedGstRate
        }
        val hsn = item.hsnCode?.takeIf { it.isNotBlank() && it != "9999" }
        val unitPrice = ClassifyItemsUseCase.computeUnitPrice(item)

        if (hsn != null) {
            val matched = ClassifyItemsUseCase.selectBestRateForHsn(hsn, item.name, unitPrice, rates)
            if (matched != null) return matched.rate
        }
        return null
    }

    private fun deriveChargedRate(item: BillItem): Double? {
        val tax = (item.cgst ?: 0.0) + (item.sgst ?: 0.0) + (item.igst ?: 0.0)
        if (tax > 0.0 && item.taxableValue > 0.0) {
            return String.format(Locale.US, "%.1f", (tax / item.taxableValue) * 100.0).toDouble()
        }
        return null
    }
}
