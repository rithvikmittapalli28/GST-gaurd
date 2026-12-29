package com.billguard.app.domain.service

import com.billguard.app.domain.model.GstinRecord

interface GstinLookupService {
    suspend fun lookupGstin(gstin: String): Result<GstinRecord>
}
