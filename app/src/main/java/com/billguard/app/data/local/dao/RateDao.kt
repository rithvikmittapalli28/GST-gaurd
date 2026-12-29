package com.billguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.billguard.app.data.local.entity.RateEntryEntity

@Dao
interface RateDao {
    @Query("SELECT * FROM gst_rate_table WHERE hsnCode = :hsnCode")
    suspend fun getRatesByHsn(hsnCode: String): List<RateEntryEntity>

    @Query("SELECT * FROM gst_rate_table WHERE description LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%'")
    suspend fun searchRates(query: String): List<RateEntryEntity>

    @Query("SELECT * FROM gst_rate_table")
    suspend fun getAllRates(): List<RateEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRates(rates: List<RateEntryEntity>)

    @Query("DELETE FROM gst_rate_table")
    suspend fun clearAllRates()

    @Query("SELECT COUNT(*) FROM gst_rate_table")
    suspend fun getCount(): Int
}
