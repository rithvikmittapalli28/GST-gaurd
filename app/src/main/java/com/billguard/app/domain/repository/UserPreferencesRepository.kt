package com.billguard.app.domain.repo

import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val isDataContributionEnabled: Flow<Boolean>
    val hasCompletedOnboarding: Flow<Boolean>
    val selectedLanguage: Flow<String>
    val geminiApiKey: Flow<String>

    suspend fun setDataContributionEnabled(enabled: Boolean)
    suspend fun setOnboardingCompleted(completed: Boolean)
    suspend fun setSelectedLanguage(languageCode: String)
    suspend fun setGeminiApiKey(apiKey: String)
    
    suspend fun getCategoryOverride(storeOrItemName: String): String?
    suspend fun saveCategoryOverride(storeOrItemName: String, categoryName: String)
    suspend fun clearAllOverrides()
}
