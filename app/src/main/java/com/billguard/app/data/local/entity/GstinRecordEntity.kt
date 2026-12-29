package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "gstin_records")
data class GstinRecordEntity(
    @PrimaryKey val gstin: String,
    val legalName: String,
    val tradeName: String,
    val status: String,
    val registrationType: String,
    val stateCode: String,
    val stateName: String,
    val cachedAtTimestamp: Long
)
