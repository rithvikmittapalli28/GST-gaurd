package com.billguard.app.domain.usecase

import android.content.Context
import com.billguard.app.domain.model.Bill
import com.billguard.app.domain.model.BillItem
import com.billguard.app.domain.model.CategoryClassification
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.repo.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import javax.inject.Inject

class CategorizeBillUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userPreferencesRepository: UserPreferencesRepository
) {

    private val keywordsMap: Map<String, List<String>> by lazy {
        loadCategoryKeywords()
    }

    suspend fun categorizeItem(item: BillItem, storeName: String?): CategoryClassification {
        // 1. User overrides (Item-level or Store-level)
        val itemOverride = userPreferencesRepository.getCategoryOverride(item.name)
        if (itemOverride != null) {
            return CategoryClassification(
                category = ExpenseCategory.fromDisplayName(itemOverride),
                confidence = 1.0f,
                source = "OVERRIDE"
            )
        }

        if (!storeName.isNullOrBlank()) {
            val storeOverride = userPreferencesRepository.getCategoryOverride(storeName)
            if (storeOverride != null) {
                return CategoryClassification(
                    category = ExpenseCategory.fromDisplayName(storeOverride),
                    confidence = 0.95f,
                    source = "OVERRIDE"
                )
            }
        }

        // 2. HSN chapter rule
        item.hsnCode?.let { hsn ->
            val hsnCat = mapHsnChapterToCategory(hsn)
            if (hsnCat != null) {
                return CategoryClassification(category = hsnCat, confidence = 0.9f, source = "RULE")
            }
        }

        // 3. Keyword matching
        val itemNameLower = item.name.lowercase()
        for ((catName, keywords) in keywordsMap) {
            for (keyword in keywords) {
                if (itemNameLower.contains(keyword.lowercase())) {
                    return CategoryClassification(
                        category = ExpenseCategory.fromDisplayName(catName),
                        confidence = 0.85f,
                        source = "RULE"
                    )
                }
            }
        }

        return CategoryClassification(category = ExpenseCategory.OTHER, confidence = 0.4f, source = "RULE")
    }

    suspend fun derivePrimaryCategory(bill: Bill, categorizedItems: List<BillItem>): ExpenseCategory {
        if (!bill.storeName.isNullOrBlank()) {
            val storeOverride = userPreferencesRepository.getCategoryOverride(bill.storeName)
            if (storeOverride != null) {
                return ExpenseCategory.fromDisplayName(storeOverride)
            }
        }

        if (categorizedItems.isEmpty()) return ExpenseCategory.OTHER

        val spendByCategory = categorizedItems.groupBy { it.category }
            .mapValues { entry -> entry.value.sumOf { it.taxableValue.coerceAtLeast(it.lineTotal) } }

        return spendByCategory.maxByOrNull { it.value }?.key ?: ExpenseCategory.OTHER
    }

    private fun mapHsnChapterToCategory(hsn: String): ExpenseCategory? {
        val clean = hsn.trim()
        if (clean.startsWith("4016")) return ExpenseCategory.EDUCATION // Erasers
        if (clean.startsWith("4015")) return ExpenseCategory.MEDICAL // Surgical gloves
        if (clean.startsWith("4011")) return ExpenseCategory.TRAVEL // Tyres
        if (clean.startsWith("3406")) return ExpenseCategory.HOME_FURNITURE // Candles
        if (clean.startsWith("7310") || clean.startsWith("7326")) return ExpenseCategory.EDUCATION // Geometry boxes
        if (clean.startsWith("8712") || clean.startsWith("8714")) return ExpenseCategory.TRAVEL // Bicycles
        if (clean.startsWith("9603") || clean.startsWith("9615") || clean.startsWith("9619")) return ExpenseCategory.PERSONAL_CARE
        if (clean.startsWith("9608") || clean.startsWith("9609")) return ExpenseCategory.EDUCATION
        if (clean.startsWith("9971")) return ExpenseCategory.MEDICAL // Insurance exemption
        if (clean.startsWith("9997")) return ExpenseCategory.PERSONAL_CARE // Beauty salon
        if (clean.startsWith("9963")) return ExpenseCategory.DINING

        val chapter = clean.take(2)
        return when (chapter) {
            "01", "02", "03", "04", "07", "08", "09", "10", "11", "12", "13",
            "15", "16", "17", "18", "19", "20", "21", "22", "35" -> ExpenseCategory.GROCERIES
            "28", "30", "38", "90" -> ExpenseCategory.MEDICAL
            "41", "42", "54", "55", "56", "58", "59", "61", "62", "63", "64", "65" -> ExpenseCategory.CLOTHING_FOOTWEAR
            "84", "85" -> ExpenseCategory.ELECTRONICS
            "27" -> ExpenseCategory.FUEL
            "34", "36", "44", "57", "66", "68", "69", "73", "74", "76", "83", "94", "97" -> ExpenseCategory.HOME_FURNITURE
            "33" -> ExpenseCategory.PERSONAL_CARE
            "48", "49", "82" -> ExpenseCategory.EDUCATION
            "87", "89" -> ExpenseCategory.TRAVEL
            "99" -> ExpenseCategory.TRAVEL
            else -> null
        }
    }

    private fun loadCategoryKeywords(): Map<String, List<String>> {
        return try {
            val jsonString = context.assets.open("category_keywords.json").bufferedReader().use { it.readText() }
            Json.decodeFromString(jsonString)
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
