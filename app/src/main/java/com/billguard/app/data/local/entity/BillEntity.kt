package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bills")
data class BillEntity(
    @PrimaryKey val id: String,
    val gstin: String?,
    val storeName: String?,
    val invoiceNumber: String?,
    val invoiceDate: String?,
    val totalTax: Double?,
    val grandTotal: Double?,
    val primaryCategory: String,
    val overallStatus: String,
    val totalPossibleOvercharge: Double,
    val createdAtTimestamp: Long
)
