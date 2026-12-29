package com.billguard.app.domain.service

import com.billguard.app.domain.model.StrictBillJson
import com.billguard.app.domain.model.ExpenseCategory

interface LlmService {
    suspend fun extractBillFromRawText(rawOcrText: String): Result<StrictBillJson>

    suspend fun extractBillFromImageAndText(
        imageBytes: ByteArray,
        mimeType: String,
        rawOcrText: String
    ): Result<StrictBillJson> = extractBillFromRawText(rawOcrText)

    suspend fun classifyItem(itemName: String, relevantRateRows: String): Result<Pair<String, ExpenseCategory>>
}
