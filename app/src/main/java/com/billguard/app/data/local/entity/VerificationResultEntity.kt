package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "verification_results")
data class VerificationResultEntity(
    @PrimaryKey val billId: String,
    val gstin: String?,
    val overallStatus: String,
    val isGstinValid: Boolean,
    val gstinStatus: String?,
    val isCompositionScheme: Boolean,
    val storeNameMatchScore: Float,
    val totalPossibleOvercharge: Double,
    val calculationConsistent: Boolean,
    val notesJson: String
)
