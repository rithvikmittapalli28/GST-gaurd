package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bill_items",
    foreignKeys = [
        ForeignKey(
            entity = BillEntity::class,
            parentColumns = ["id"],
            childColumns = ["billId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["billId"])]
)
data class BillItemEntity(
    @PrimaryKey val id: String,
    val billId: String,
    val name: String,
    val quantity: Double,
    val unitPrice: Double,
    val taxableValue: Double,
    val gstRateCharged: Double?,
    val cgst: Double?,
    val sgst: Double?,
    val igst: Double?,
    val lineTotal: Double,
    val hsnCode: String?,
    val expectedGstRate: Double?,
    val possibleOverchargeAmount: Double,
    val category: String,
    val hasRateMismatch: Boolean
)
