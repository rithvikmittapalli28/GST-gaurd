package com.billguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.billguard.app.data.local.entity.GstinRecordEntity

@Dao
interface GstinDao {
    @Query("SELECT * FROM gstin_records WHERE gstin = :gstin LIMIT 1")
    suspend fun getGstinRecord(gstin: String): GstinRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGstinRecord(record: GstinRecordEntity)

    @Query("DELETE FROM gstin_records WHERE cachedAtTimestamp < :expiryTimestamp")
    suspend fun deleteExpiredRecords(expiryTimestamp: Long)

    @Query("DELETE FROM gstin_records")
    suspend fun clearAll()
}
