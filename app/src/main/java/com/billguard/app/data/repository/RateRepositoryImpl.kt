package com.billguard.app.data.repository

import android.content.Context
import com.billguard.app.data.local.dao.RateDao
import com.billguard.app.data.local.entity.RateEntryEntity
import com.billguard.app.domain.model.RateEntry
import com.billguard.app.domain.repo.RateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class RateEntryJson(
    val hsn_code: String,
    val description: String,
    val category: String,
    val rate: Double,
    val price_threshold: Double? = null,
    val effective_from: String,
    val effective_to: String? = null
)

@Singleton
class RateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rateDao: RateDao
) : RateRepository {

    companion object {
        // Bump whenever rate_table.json is updated so existing app installs re-seed cleanly.
        private const val RATE_TABLE_VERSION = 2
        private const val PREFS_NAME = "billguard_rate_meta"
        private const val KEY_VERSION = "rate_table_version"
    }

    private val seedMutex = Mutex()
    private val jsonParser = Json { ignoreUnknownKeys = true }

    override suspend fun getRatesForHsn(hsnCode: String): List<RateEntry> {
        seedDatabaseIfNeeded()
        return rateDao.getRatesByHsn(hsnCode).map { it.toDomain() }
    }

    override suspend fun searchRatesByKeyword(keyword: String): List<RateEntry> {
        seedDatabaseIfNeeded()
        return rateDao.searchRates(keyword).map { it.toDomain() }
    }

    override suspend fun getAllRates(): List<RateEntry> {
        seedDatabaseIfNeeded()
        return rateDao.getAllRates().map { it.toDomain() }
    }

    override suspend fun insertRates(rates: List<RateEntry>) {
        rateDao.insertRates(rates.map { it.toEntity() })
    }

    private suspend fun seedDatabaseIfNeeded() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val installedVersion = prefs.getInt(KEY_VERSION, 0)
        if (installedVersion == RATE_TABLE_VERSION && rateDao.getCount() > 0) {
            return
        }

        seedMutex.withLock {
            val currentVersion = prefs.getInt(KEY_VERSION, 0)
            if (currentVersion != RATE_TABLE_VERSION || rateDao.getCount() == 0) {
                try {
                    val jsonString = context.assets.open("rate_table.json").bufferedReader().use { it.readText() }
                    val parsed = jsonParser.decodeFromString<List<RateEntryJson>>(jsonString)
                    val entities = parsed.map {
                        RateEntryEntity(
                            hsnCode = it.hsn_code,
                            description = it.description,
                            category = it.category,
                            rate = it.rate,
                            priceThreshold = it.price_threshold,
                            effectiveFrom = it.effective_from,
                            effectiveTo = it.effective_to
                        )
                    }
                    rateDao.clearAllRates()
                    rateDao.insertRates(entities)
                    prefs.edit().putInt(KEY_VERSION, RATE_TABLE_VERSION).apply()
                } catch (_: Exception) {}
            }
        }
    }

    private fun RateEntryEntity.toDomain() = RateEntry(
        id = id,
        hsnCode = hsnCode,
        description = description,
        category = category,
        rate = rate,
        priceThreshold = priceThreshold,
        effectiveFrom = effectiveFrom,
        effectiveTo = effectiveTo
    )

    private fun RateEntry.toEntity() = RateEntryEntity(
        id = id,
        hsnCode = hsnCode,
        description = description,
        category = category,
        rate = rate,
        priceThreshold = priceThreshold,
        effectiveFrom = effectiveFrom,
        effectiveTo = effectiveTo
    )
}
