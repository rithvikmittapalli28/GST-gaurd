package com.billguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.billguard.app.data.local.entity.CategoryOverrideEntity

@Dao
interface CategoryOverrideDao {
    @Query("SELECT categoryName FROM category_overrides WHERE storeOrItemName = :name LIMIT 1")
    suspend fun getOverride(name: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOverride(override: CategoryOverrideEntity)

    @Query("DELETE FROM category_overrides")
    suspend fun clearAll()
}
