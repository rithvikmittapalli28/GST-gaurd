package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gst_rate_table",
    indices = [Index(value = ["hsnCode"])]
)
data class RateEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hsnCode: String,
    val description: String,
    val category: String,
    val rate: Double,
    val priceThreshold: Double?,
    val effectiveFrom: String,
    val effectiveTo: String?
)
