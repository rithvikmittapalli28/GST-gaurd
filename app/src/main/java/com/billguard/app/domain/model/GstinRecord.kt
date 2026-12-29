package com.billguard.app.domain.model

data class GstinRecord(
    val gstin: String,
    val legalName: String,
    val tradeName: String,
    val status: String, // Active, Cancelled, Suspended
    val registrationType: String, // Regular, Composition
    val stateCode: String,
    val stateName: String,
    val cachedAtTimestamp: Long = System.currentTimeMillis()
) {
    val isCompositionScheme: Boolean
        get() = registrationType.contains("Composition", ignoreCase = true)
        
    val isActive: Boolean
        get() = status.equals("Active", ignoreCase = true)
}

data class GstinValidationResult(
    val isValidFormat: Boolean,
    val isChecksumValid: Boolean,
    val isValidStateCode: Boolean,
    val stateName: String?,
    val record: GstinRecord?,
    val storeNameMatchScore: Float, // 0.0 to 1.0
    val failureReason: String? = null
)
