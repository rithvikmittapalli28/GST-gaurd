package com.billguard.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.billguard.app.data.local.entity.PendingUploadEntity

@Dao
interface PendingUploadDao {
    @Query("SELECT * FROM pending_uploads ORDER BY timestamp ASC")
    suspend fun getAllPending(): List<PendingUploadEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPending(upload: PendingUploadEntity)

    @Query("DELETE FROM pending_uploads WHERE invoiceHash = :hash")
    suspend fun deletePending(hash: String)

    @Query("DELETE FROM pending_uploads")
    suspend fun clearAll()
}
