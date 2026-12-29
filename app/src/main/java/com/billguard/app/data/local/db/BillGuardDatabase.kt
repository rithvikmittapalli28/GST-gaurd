package com.billguard.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.billguard.app.data.local.dao.*
import com.billguard.app.data.local.entity.*

@Database(
    entities = [
        BillEntity::class,
        BillItemEntity::class,
        GstinRecordEntity::class,
        RateEntryEntity::class,
        CategoryOverrideEntity::class,
        VerificationResultEntity::class,
        DisputeReportEntity::class,
        PendingUploadEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class BillGuardDatabase : RoomDatabase() {
    abstract fun billDao(): BillDao
    abstract fun gstinDao(): GstinDao
    abstract fun rateDao(): RateDao
    abstract fun categoryOverrideDao(): CategoryOverrideDao
    abstract fun pendingUploadDao(): PendingUploadDao
}
