package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "dispute_reports")
data class DisputeReportEntity(
    @PrimaryKey val id: String,
    val gstin: String,
    val reason: String,
    val contactEmail: String?,
    val createdAtTimestamp: Long,
    val status: String
)
