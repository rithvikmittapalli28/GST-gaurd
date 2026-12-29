package com.billguard.app.domain.service

import android.net.Uri

interface OcrService {
    suspend fun recognizeTextFromUri(imageUri: Uri): Result<String>
}
