package com.billguard.app.domain.usecase

import com.billguard.app.domain.model.BillItem
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.model.RateEntry
import com.billguard.app.domain.repo.RateRepository
import com.billguard.app.domain.service.LlmService
import javax.inject.Inject

class ClassifyItemsUseCase @Inject constructor(
    private val rateRepository: RateRepository,
    private val llmService: LlmService
) {

    suspend operator fun invoke(item: BillItem, storeName: String? = null): BillItem {
        val allRates = rateRepository.getAllRates()
        val unitPrice = computeUnitPrice(item)

        val hsnResult = if (!item.hsnCode.isNullOrBlank() && item.hsnCode != "9999") {
            selectBestRateForHsnWithOverlap(item.hsnCode, item.name, unitPrice, allRates)
        } else null

        val nameResult = findBestRateByItemNameWithScore(item.name, unitPrice, allRates)

        // If HSN has direct keyword overlap with item name (or no strong keyword match exists), trust HSN.
        // If OCR misread HSN into an unrelated 0% item (e.g. 0406 Paneer for "AMLA MASALA"), let strong item-name match win.
        if (hsnResult != null && (hsnResult.overlap > 0 || nameResult == null || nameResult.score < 10)) {
            return item.copy(
                expectedGstRate = hsnResult.entry.rate,
                category = ExpenseCategory.fromDisplayName(hsnResult.entry.category)
            )
        }

        if (nameResult != null) {
            return item.copy(
                hsnCode = item.hsnCode ?: nameResult.entry.hsnCode,
                expectedGstRate = nameResult.entry.rate,
                category = ExpenseCategory.fromDisplayName(nameResult.entry.category)
            )
        }

        if (hsnResult != null) {
            return item.copy(
                expectedGstRate = hsnResult.entry.rate,
                category = ExpenseCategory.fromDisplayName(hsnResult.entry.category)
            )
        }

        // Semantic category inference from item + store context
        val inferredCategory = inferCategoryFromContext(item.name, storeName)
        if (inferredCategory != ExpenseCategory.OTHER) {
            val defaultRate = defaultExcelRateForCategory(inferredCategory, unitPrice)
            return item.copy(
                expectedGstRate = defaultRate,
                category = inferredCategory
            )
        }

        // Grounded LLM fallback if configured
        val contextRows = allRates.take(30).joinToString("\n") {
            "${it.hsnCode} | ${it.description} | ${it.rate}% | ${it.category}"
        }
        val llmResult = llmService.classifyItem(item.name, contextRows)
        if (llmResult.isSuccess) {
            val (hsn, category) = llmResult.getOrThrow()
            val matchedEntry = selectBestRateForHsn(hsn, item.name, unitPrice, allRates)
            if (matchedEntry != null) {
                return item.copy(
                    hsnCode = item.hsnCode ?: hsn,
                    expectedGstRate = matchedEntry.rate,
                    category = category
                )
            } else if (category != ExpenseCategory.OTHER) {
                return item.copy(
                    hsnCode = item.hsnCode ?: hsn,
                    expectedGstRate = defaultExcelRateForCategory(category, unitPrice),
                    category = category
                )
            }
        }

        return item.copy(
            hsnCode = item.hsnCode ?: "9999",
            expectedGstRate = item.gstRateCharged ?: 18.0,
            category = ExpenseCategory.OTHER
        )
    }

    private data class ScoredRateMatch(val entry: RateEntry, val score: Int)

    private fun findBestRateByItemNameWithScore(
        itemName: String,
        unitPrice: Double,
        allRates: List<RateEntry>
    ): ScoredRateMatch? {
        val tokens = tokenizeName(itemName)
        if (tokens.isEmpty()) return null

        var bestScore = 0
        val topEntries = mutableListOf<RateEntry>()

        for (entry in allRates) {
            val descLower = entry.description.lowercase()
            val descTokens = tokenizeName(descLower)
            var score = 0

            for (token in tokens) {
                if (token in descTokens) {
                    score += 10
                } else if (token.length >= 4 && descLower.contains(token)) {
                    score += 5
                } else if (descTokens.any { it.length >= 4 && token.contains(it) }) {
                    score += 4
                }
            }

            if (score > 0) {
                if (score > bestScore) {
                    bestScore = score
                    topEntries.clear()
                    topEntries.add(entry)
                } else if (score == bestScore) {
                    topEntries.add(entry)
                }
            }
        }

        val resolved = resolvePriceThreshold(topEntries, unitPrice) ?: return null
        return ScoredRateMatch(resolved, bestScore)
    }

    private fun inferCategoryFromContext(itemName: String, storeName: String?): ExpenseCategory {
        val combined = "$itemName ${storeName.orEmpty()}".lowercase()
        return when {
            containsAny(
                combined,
                "date", "dates", "nut", "nuts", "amla", "seed", "seeds", "makhana", "makana",
                "bazaar", "grocery", "kirana", "supermarket", "provision", "food", "milk", "paneer",
                "butter", "ghee", "cheese", "bread", "roti", "rice", "atta", "biscuit", "chocolate",
                "noodle", "pasta", "ice cream", "juice", "namkeen", "snack", "mart", "fresh"
            ) -> ExpenseCategory.GROCERIES

            containsAny(
                combined,
                "pharma", "pharmacy", "medical", "chemist", "drug", "hospital", "clinic",
                "tablet", "capsule", "syrup", "medicine", "apollo", "medplus", "opticals", "spectacle"
            ) -> ExpenseCategory.MEDICAL

            containsAny(
                combined,
                "shirt", "t-shirt", "tshirt", "pant", "trouser", "jeans", "saree", "kurta",
                "textile", "clothing", "garment", "apparel", "shoe", "sandal", "sneaker",
                "slipper", "footwear", "fashion", "trends", "lifestyle", "max", "zudio", "bata", "metro"
            ) -> ExpenseCategory.CLOTHING_FOOTWEAR

            containsAny(
                combined,
                "restaurant", "cafe", "bakery", "sweets", "dhaba", "biryani", "dosa",
                "pizza", "burger", "swiggy", "zomato", "kitchen", "udupi", "bistro"
            ) -> ExpenseCategory.DINING

            containsAny(
                combined,
                "mobile", "smartphone", "laptop", "computer", "electronic", "digital",
                "croma", "reliance digital", "vijay sales", "television", "dishwasher", "charger", "headphone"
            ) -> ExpenseCategory.ELECTRONICS

            containsAny(
                combined,
                "soap", "shampoo", "toothpaste", "toothbrush", "hair oil", "cosmetic", "salon", "face wash", "diaper"
            ) -> ExpenseCategory.PERSONAL_CARE

            containsAny(
                combined,
                "notebook", "book", "pencil", "eraser", "sharpener", "geometry", "stationery", "school", "college"
            ) -> ExpenseCategory.EDUCATION

            containsAny(
                combined,
                "petrol", "diesel", "cng", "lpg", "fuel", "hpcl", "bpcl", "iocl", "petroleum"
            ) -> ExpenseCategory.FUEL

            containsAny(
                combined,
                "furniture", "utensil", "cookware", "kitchenware", "chair", "table", "sofa", "quilt", "cement", "hardware"
            ) -> ExpenseCategory.HOME_FURNITURE

            containsAny(
                combined,
                "flight", "train", "uber", "ola", "taxi", "cab", "hotel", "airlines", "indigo", "bicycle", "tyre"
            ) -> ExpenseCategory.TRAVEL

            else -> ExpenseCategory.OTHER
        }
    }

    private fun defaultExcelRateForCategory(category: ExpenseCategory, unitPrice: Double): Double {
        return when (category) {
            ExpenseCategory.GROCERIES -> 5.0
            ExpenseCategory.DINING -> 5.0
            ExpenseCategory.MEDICAL -> 5.0
            ExpenseCategory.PERSONAL_CARE -> 5.0
            ExpenseCategory.HOME_FURNITURE -> 5.0
            ExpenseCategory.EDUCATION -> 0.0
            ExpenseCategory.CLOTHING_FOOTWEAR -> if (unitPrice <= 2500.0) 5.0 else 18.0
            ExpenseCategory.ELECTRONICS -> 18.0
            ExpenseCategory.TRAVEL -> 18.0
            ExpenseCategory.FUEL -> 18.0
            ExpenseCategory.OTHER -> 18.0
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean {
        return keywords.any { kw -> text.contains(kw) }
    }

    companion object {
        data class HsnMatchWithOverlap(val entry: RateEntry, val overlap: Int)

        fun computeUnitPrice(item: BillItem): Double {
            return if (item.quantity > 0.0 && item.taxableValue > 0.0) {
                item.taxableValue / item.quantity
            } else if (item.unitPrice > 0.0) {
                item.unitPrice
            } else {
                item.lineTotal
            }
        }

        fun selectBestRateForHsn(
            hsnCode: String,
            itemName: String,
            unitPrice: Double,
            rates: List<RateEntry>
        ): RateEntry? = selectBestRateForHsnWithOverlap(hsnCode, itemName, unitPrice, rates)?.entry

        fun selectBestRateForHsnWithOverlap(
            hsnCode: String,
            itemName: String,
            unitPrice: Double,
            rates: List<RateEntry>
        ): HsnMatchWithOverlap? {
            val cleanHsn = hsnCode.trim()
            val exactMatches = rates.filter { it.hsnCode == cleanHsn }
            val candidates = when {
                exactMatches.isNotEmpty() -> exactMatches
                cleanHsn.length >= 4 -> {
                    val prefix4 = cleanHsn.take(4)
                    val p4Matches = rates.filter { it.hsnCode == prefix4 }
                    if (p4Matches.isNotEmpty()) p4Matches
                    else {
                        val chapter = cleanHsn.take(2)
                        rates.filter { it.hsnCode == chapter }
                    }
                }
                else -> rates.filter { it.hsnCode.startsWith(cleanHsn) }
            }

            if (candidates.isEmpty()) return null

            val itemTokens = tokenizeName(itemName)
            val scored = candidates.map { entry ->
                val descTokens = tokenizeName(entry.description)
                val overlap = itemTokens.count { t ->
                    t in descTokens || (t.length >= 4 && entry.description.lowercase().contains(t))
                }
                entry to overlap
            }
            val maxOverlap = scored.maxOf { it.second }
            val filtered = if (maxOverlap > 0) {
                scored.filter { it.second == maxOverlap }.map { it.first }
            } else {
                candidates
            }

            val best = resolvePriceThreshold(filtered, unitPrice) ?: return null
            return HsnMatchWithOverlap(best, maxOverlap)
        }

        fun resolvePriceThreshold(candidates: List<RateEntry>, unitPrice: Double): RateEntry? {
            if (candidates.isEmpty()) return null
            val thresholdEntries = candidates.filter { it.priceThreshold != null }.sortedBy { it.priceThreshold }
            for (entry in thresholdEntries) {
                val threshold = entry.priceThreshold ?: continue
                if (unitPrice <= threshold) return entry
            }
            return candidates.firstOrNull { it.priceThreshold == null } ?: candidates.first()
        }

        private fun tokenizeName(input: String): Set<String> {
            return input.lowercase()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .split(Regex("\\s+"))
                .filter { it.length >= 2 && it !in STOP_WORDS }
                .toSet()
        }

        private val STOP_WORDS = setOf(
            "of", "or", "in", "by", "to", "for", "and", "not", "per", "the", "with", "than",
            "other", "all", "goods", "articles", "rs", "sale", "value", "plain", "pack"
        )
    }
}
