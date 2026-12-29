package com.billguard.app.domain.repo

import com.billguard.app.domain.model.RateEntry

interface RateRepository {
    suspend fun getRatesForHsn(hsnCode: String): List<RateEntry>
    suspend fun searchRatesByKeyword(keyword: String): List<RateEntry>
    suspend fun getAllRates(): List<RateEntry>
    suspend fun insertRates(rates: List<RateEntry>)
}
