package com.billguard.app.data.remote.service

import com.billguard.app.domain.model.GstinRecord
import com.billguard.app.domain.service.GstinLookupService
import kotlinx.coroutines.delay
import javax.inject.Inject

class FakeGstinLookupService @Inject constructor() : GstinLookupService {

    // Pre-populated realistic records for testing
    private val mockDirectory = mapOf(
        "29AAAAA0000A1ZY" to GstinRecord(
            gstin = "29AAAAA0000A1ZY",
            legalName = "RETAIL SMART PRIVATE LIMITED",
            tradeName = "Smart Supermarket",
            status = "Active",
            registrationType = "Regular",
            stateCode = "29",
            stateName = "Karnataka"
        ),
        "27ABCDE1234F1Z5" to GstinRecord(
            gstin = "27ABCDE1234F1Z5",
            legalName = "APEX CLOTHING ENTERPRISE",
            tradeName = "Apex Fashion Studio",
            status = "Active",
            registrationType = "Regular",
            stateCode = "27",
            stateName = "Maharashtra"
        ),
        "36AABCS1429B1ZB" to GstinRecord(
            gstin = "36AABCS1429B1ZB",
            legalName = "CHAI POINT PROPRIETORSHIP",
            tradeName = "Corner Tea Stall",
            status = "Active",
            registrationType = "Composition",
            stateCode = "36",
            stateName = "Telangana"
        )
    )

    override suspend fun lookupGstin(gstin: String): Result<GstinRecord> {
        delay(400) // Simulating network latency
        val cleanGstin = gstin.trim().uppercase()
        val found = mockDirectory[cleanGstin]
        return if (found != null) {
            Result.success(found)
        } else {
            // Generates synthetic valid response for unknown GSTINs
            val stateCode = cleanGstin.take(2)
            Result.success(
                GstinRecord(
                    gstin = cleanGstin,
                    legalName = "REGISTERED TRADER ($cleanGstin)",
                    tradeName = "General Retail Store",
                    status = "Active",
                    registrationType = "Regular",
                    stateCode = stateCode,
                    stateName = "State $stateCode"
                )
            )
        }
    }
}
