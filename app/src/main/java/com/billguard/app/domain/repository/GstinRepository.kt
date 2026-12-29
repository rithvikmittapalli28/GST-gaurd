package com.billguard.app.domain.repo

import com.billguard.app.domain.model.GstinRecord

interface GstinRepository {
    suspend fun getCachedGstin(gstin: String): GstinRecord?
    suspend fun cacheGstin(record: GstinRecord)
    suspend fun fetchGstinOnline(gstin: String): Result<GstinRecord>
    suspend fun clearCache()
}
