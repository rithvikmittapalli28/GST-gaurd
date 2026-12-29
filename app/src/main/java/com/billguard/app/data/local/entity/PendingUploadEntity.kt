package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pending_uploads")
data class PendingUploadEntity(
    @PrimaryKey val invoiceHash: String,
    val gstin: String,
    val hasRateMismatch: Boolean,
    val hasGstinIssue: Boolean,
    val hasCalcInconsistency: Boolean,
    val timestamp: Long
)
