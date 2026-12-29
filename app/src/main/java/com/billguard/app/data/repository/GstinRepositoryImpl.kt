package com.billguard.app.data.repository

import com.billguard.app.data.local.dao.GstinDao
import com.billguard.app.data.local.entity.GstinRecordEntity
import com.billguard.app.domain.model.GstinRecord
import com.billguard.app.domain.repo.GstinRepository
import com.billguard.app.domain.service.GstinLookupService
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GstinRepositoryImpl @Inject constructor(
    private val gstinDao: GstinDao,
    private val gstinLookupService: GstinLookupService
) : GstinRepository {

    private val cacheDuration = TimeUnit.HOURS.toMillis(24)

    override suspend fun getCachedGstin(gstin: String): GstinRecord? {
        val entity = gstinDao.getGstinRecord(gstin) ?: return null
        val isExpired = System.currentTimeMillis() - entity.cachedAtTimestamp > cacheDuration
        return if (!isExpired) {
            GstinRecord(
                gstin = entity.gstin,
                legalName = entity.legalName,
                tradeName = entity.tradeName,
                status = entity.status,
                registrationType = entity.registrationType,
                stateCode = entity.stateCode,
                stateName = entity.stateName,
                cachedAtTimestamp = entity.cachedAtTimestamp
            )
        } else {
            null
        }
    }

    override suspend fun cacheGstin(record: GstinRecord) {
        gstinDao.insertGstinRecord(
            GstinRecordEntity(
                gstin = record.gstin,
                legalName = record.legalName,
                tradeName = record.tradeName,
                status = record.status,
                registrationType = record.registrationType,
                stateCode = record.stateCode,
                stateName = record.stateName,
                cachedAtTimestamp = System.currentTimeMillis()
            )
        )
    }

    override suspend fun fetchGstinOnline(gstin: String): Result<GstinRecord> {
        return gstinLookupService.lookupGstin(gstin)
    }

    override suspend fun clearCache() {
        gstinDao.clearAll()
    }
}
