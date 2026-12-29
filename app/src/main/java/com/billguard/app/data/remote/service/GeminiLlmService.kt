package com.billguard.app.data.remote.service

import android.util.Base64
import com.billguard.app.BuildConfig
import com.billguard.app.domain.model.ExpenseCategory
import com.billguard.app.domain.model.StrictBillJson
import com.billguard.app.domain.repo.UserPreferencesRepository
import com.billguard.app.domain.service.LlmService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

class GeminiLlmService @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val userPreferencesRepository: UserPreferencesRepository
) : LlmService {

    private val modelEndpoints = listOf(
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent"
    )

    private suspend fun resolveApiKey(): String {
        val userKey = userPreferencesRepository.geminiApiKey.first()
        if (userKey.isNotBlank()) return userKey
        val buildKey = BuildConfig.GEMINI_API_KEY
        if (buildKey.isNotBlank() && buildKey != "DEMO_KEY") return buildKey
        return ""
    }

    override suspend fun extractBillFromRawText(rawOcrText: String): Result<StrictBillJson> {
        return callExtractionGemini(imageBytes = null, mimeType = null, rawOcrText = rawOcrText)
    }

    override suspend fun extractBillFromImageAndText(
        imageBytes: ByteArray,
        mimeType: String,
        rawOcrText: String
    ): Result<StrictBillJson> {
        return callExtractionGemini(imageBytes = imageBytes, mimeType = mimeType, rawOcrText = rawOcrText)
    }

    private suspend fun callExtractionGemini(
        imageBytes: ByteArray?,
        mimeType: String?,
        rawOcrText: String
    ): Result<StrictBillJson> = withContext(Dispatchers.IO) {
        val apiKey = resolveApiKey()
        if (apiKey.isBlank()) {
            return@withContext Result.failure(Exception("Gemini API key is not configured"))
        }

        val prompt = """
You are a specialized Indian GST invoice parser. Read the receipt carefully (prefer the image if provided, cross-checking against the OCR text).
Rules:
1. NEVER treat store address lines, phone/mobile numbers, pincodes, bill numbers, loyalty IDs, or tax summary rows as items.
2. Read multi-line items carefully (e.g., item name on line 1, HSN/Qty/Rate/Tax%/Total on line 2).
3. Keep numbers exact. For GSTIN, verify 15-character Indian format. Date must be YYYY-MM-DD.
4. For each item: extract hsn_code if printed, quantity, unit_price, taxable_value (pre-tax base amount), gst_rate_charged (percentage number like 0, 5, 12, 18, 28, 40; if bill only prints combined CGST+SGST summary rate like 2.5% + 2.5%, use 5), cgst, sgst, igst, line_total.
5. Return ONLY raw JSON adhering strictly to this schema (no markdown fences):
{
  "gstin": string|null,
  "store_name": string|null,
  "invoice_number": string|null,
  "invoice_date": "YYYY-MM-DD"|null,
  "items": [{"name": string, "hsn_code": string|null, "quantity": number, "unit_price": number, "taxable_value": number, "gst_rate_charged": number|null, "cgst": number|null, "sgst": number|null, "igst": number|null, "line_total": number}],
  "total_tax": number|null,
  "grand_total": number|null,
  "confidence": number
}

Spatial OCR Text:
${rawOcrText.take(4000)}
""".trimIndent()

        val partsArray = JSONArray().apply {
            if (imageBytes != null && imageBytes.isNotEmpty() && !mimeType.isNullOrBlank()) {
                val base64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
                put(JSONObject().apply {
                    put("inline_data", JSONObject().apply {
                        put("mime_type", mimeType)
                        put("data", base64)
                    })
                })
            }
            put(JSONObject().apply {
                put("text", prompt)
            })
        }

        val requestBodyJson = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", partsArray)
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.0)
                put("responseMimeType", "application/json")
            })
        }

        var lastError: Exception = Exception("Gemini extraction failed")
        for (endpoint in modelEndpoints) {
            try {
                val request = Request.Builder()
                    .url("$endpoint?key=$apiKey")
                    .post(requestBodyJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val response = okHttpClient.newCall(request).execute()
                if (!response.isSuccessful) {
                    lastError = Exception("Gemini HTTP error ${response.code}")
                    continue
                }

                val responseString = response.body?.string().orEmpty()
                val rawResponseObj = JSONObject(responseString)
                val candidates = rawResponseObj.optJSONArray("candidates")
                    ?: return@withContext Result.failure(Exception("No candidate in response"))
                val content = candidates.getJSONObject(0).getJSONObject("content")
                val parts = content.getJSONArray("parts")
                val generatedText = parts.getJSONObject(0).getString("text")

                val cleanedJson = stripMarkdownFences(generatedText)
                val strictBill = json.decodeFromString<StrictBillJson>(cleanedJson)
                return@withContext Result.success(strictBill)
            } catch (e: Exception) {
                lastError = e
            }
        }
        Result.failure(lastError)
    }

    override suspend fun classifyItem(itemName: String, relevantRateRows: String): Result<Pair<String, ExpenseCategory>> = withContext(Dispatchers.IO) {
        val apiKey = resolveApiKey()
        if (apiKey.isBlank()) {
            return@withContext Result.success(Pair("9999", ExpenseCategory.OTHER))
        }

        val prompt = """
Given the following Indian GST rate entries context:
$relevantRateRows

Classify this item: "$itemName"
Return STRICT JSON in format: {"hsn_code": "...", "category": "Groceries|Medical|Travel|Clothing & Footwear|Electronics|Dining|Home & Furniture|Fuel|Education|Personal Care|Other"}
No markdown.
""".trimIndent()

        val requestBodyJson = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.0)
                put("responseMimeType", "application/json")
            })
        }

        for (endpoint in modelEndpoints) {
            try {
                val request = Request.Builder()
                    .url("$endpoint?key=$apiKey")
                    .post(requestBodyJson.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val response = okHttpClient.newCall(request).execute()
                if (!response.isSuccessful) continue

                val responseString = response.body?.string().orEmpty()
                val rawResponseObj = JSONObject(responseString)
                val candidates = rawResponseObj.optJSONArray("candidates")
                val generatedText = candidates?.getJSONObject(0)?.getJSONObject("content")
                    ?.getJSONArray("parts")?.getJSONObject(0)?.getString("text").orEmpty()
                val cleaned = stripMarkdownFences(generatedText)
                val jsonParsed = JSONObject(cleaned)
                val hsn = jsonParsed.optString("hsn_code", "9999")
                val catStr = jsonParsed.optString("category", "Other")

                return@withContext Result.success(Pair(hsn, ExpenseCategory.fromDisplayName(catStr)))
            } catch (_: Exception) {
                // try fallback model
            }
        }
        Result.success(Pair("9999", ExpenseCategory.OTHER))
    }

    private fun stripMarkdownFences(input: String): String {
        return input.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }
}
