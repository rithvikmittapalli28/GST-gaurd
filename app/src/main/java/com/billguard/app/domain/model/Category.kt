package com.billguard.app.domain.model

enum class ExpenseCategory(val displayName: String) {
    GROCERIES("Groceries"),
    MEDICAL("Medical"),
    TRAVEL("Travel"),
    CLOTHING_FOOTWEAR("Clothing & Footwear"),
    ELECTRONICS("Electronics"),
    DINING("Dining"),
    HOME_FURNITURE("Home & Furniture"),
    FUEL("Fuel"),
    EDUCATION("Education"),
    PERSONAL_CARE("Personal Care"),
    OTHER("Other");

    companion object {
        fun fromDisplayName(name: String): ExpenseCategory {
            return entries.find { it.displayName.equals(name, ignoreCase = true) } ?: OTHER
        }
    }
}

data class CategoryClassification(
    val category: ExpenseCategory,
    val confidence: Float,
    val source: String // "OVERRIDE", "RULE", "LLM"
)
