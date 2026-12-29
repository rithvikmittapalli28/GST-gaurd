package com.billguard.app.domain.usecase

import android.content.Context
import com.billguard.app.domain.model.GstinRecord
import com.billguard.app.domain.model.GstinValidationResult
import com.billguard.app.domain.repo.GstinRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import java.util.regex.Pattern
import javax.inject.Inject

class ValidateGstinUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gstinRepository: GstinRepository
) {

    private val gstinPattern = Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}$")
    private val conversionChars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    private val stateCodesMap: Map<String, String> by lazy {
        loadStateCodes()
    }

    suspend operator fun invoke(gstin: String?, billStoreName: String?): GstinValidationResult {
        if (gstin.isNullOrBlank()) {
            return GstinValidationResult(
                isValidFormat = false,
                isChecksumValid = false,
                isValidStateCode = false,
                stateName = null,
                record = null,
                storeNameMatchScore = 0.0f,
                failureReason = "GSTIN is missing"
            )
        }

        val cleanGstin = gstin.trim().uppercase()

        // 1. Format check
        val isFormatValid = gstinPattern.matcher(cleanGstin).matches()
        if (!isFormatValid) {
            return GstinValidationResult(
                isValidFormat = false,
                isChecksumValid = false,
                isValidStateCode = false,
                stateName = null,
                record = null,
                storeNameMatchScore = 0.0f,
                failureReason = "Invalid GSTIN format pattern"
            )
        }

        // 2. Mod-36 Checksum
        val isChecksumValid = verifyMod36Checksum(cleanGstin)
        if (!isChecksumValid) {
            return GstinValidationResult(
                isValidFormat = true,
                isChecksumValid = false,
                isValidStateCode = false,
                stateName = null,
                record = null,
                storeNameMatchScore = 0.0f,
                failureReason = "GSTIN checksum check digit mismatch"
            )
        }

        // 3. State code check
        val stateCode = cleanGstin.substring(0, 2)
        val stateName = stateCodesMap[stateCode]
        val isValidStateCode = stateName != null
        if (!isValidStateCode) {
            return GstinValidationResult(
                isValidFormat = true,
                isChecksumValid = true,
                isValidStateCode = false,
                stateName = null,
                record = null,
                storeNameMatchScore = 0.0f,
                failureReason = "Invalid State Code ($stateCode)"
            )
        }

        // 4. Online lookup & 24h cache
        var record = gstinRepository.getCachedGstin(cleanGstin)
        if (record == null) {
            val onlineResult = gstinRepository.fetchGstinOnline(cleanGstin)
            if (onlineResult.isSuccess) {
                record = onlineResult.getOrNull()
                record?.let { gstinRepository.cacheGstin(it) }
            }
        }

        // 5. Store name fuzzy match
        val matchScore = if (record != null && !billStoreName.isNullOrBlank()) {
            calculateFuzzyScore(billStoreName, record.legalName, record.tradeName)
        } else {
            0.5f
        }

        return GstinValidationResult(
            isValidFormat = true,
            isChecksumValid = true,
            isValidStateCode = true,
            stateName = stateName,
            record = record,
            storeNameMatchScore = matchScore,
            failureReason = if (record == null) "GSTIN could not be verified online" else null
        )
    }

    /**
     * Official Indian GSTIN Mod-36 checksum algorithm on first 14 characters.
     * Weights alternate between 1 and 2:
     * factor = 1 for even index (0-based: 0, 2, 4...), 2 for odd index (1, 3, 5...)
     * For each char c:
     * codePoint = index of c in "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
     * product = codePoint * factor
     * quotient = product / 36
     * remainder = product % 36
     * sum += quotient + remainder
     * checkDigit = (36 - (sum % 36)) % 36
     */
    fun verifyMod36Checksum(gstin: String): Boolean {
        if (gstin.length != 15) return false

        var sum = 0
        for (i in 0 until 14) {
            val c = gstin[i]
            val codePoint = conversionChars.indexOf(c)
            if (codePoint == -1) return false

            val factor = if (i % 2 == 0) 1 else 2
            val product = codePoint * factor
            val quotient = product / 36
            val remainder = product % 36
            sum += quotient + remainder
        }

        val checkCodePoint = (36 - (sum % 36)) % 36
        val expectedCheckChar = conversionChars[checkCodePoint]

        return gstin[14] == expectedCheckChar
    }

    private fun calculateFuzzyScore(billName: String, legalName: String, tradeName: String): Float {
        val s1 = jaccardSimilarity(billName.lowercase(), legalName.lowercase())
        val s2 = jaccardSimilarity(billName.lowercase(), tradeName.lowercase())
        return maxOf(s1, s2)
    }

    private fun jaccardSimilarity(str1: String, str2: String): Float {
        val set1 = str1.split("\\s+".toRegex()).filter { it.isNotBlank() }.toSet()
        val set2 = str2.split("\\s+".toRegex()).filter { it.isNotBlank() }.toSet()
        if (set1.isEmpty() || set2.isEmpty()) return 0.0f
        val intersection = set1.intersect(set2).size
        val union = set1.union(set2).size
        return intersection.toFloat() / union.toFloat()
    }

    private fun loadStateCodes(): Map<String, String> {
        return try {
            val jsonString = context.assets.open("state_codes.json").bufferedReader().use { it.readText() }
            Json.decodeFromString(jsonString)
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
