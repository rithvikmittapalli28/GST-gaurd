package com.billguard.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "category_overrides")
data class CategoryOverrideEntity(
    @PrimaryKey val storeOrItemName: String,
    val categoryName: String,
    val updatedAtTimestamp: Long
)
