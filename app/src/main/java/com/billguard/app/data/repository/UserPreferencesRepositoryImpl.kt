package com.billguard.app.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.billguard.app.data.local.dao.CategoryOverrideDao
import com.billguard.app.data.local.entity.CategoryOverrideEntity
import com.billguard.app.domain.repo.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserPreferencesRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val categoryOverrideDao: CategoryOverrideDao
) : UserPreferencesRepository {

    private object Keys {
        val DATA_CONTRIBUTION = booleanPreferencesKey("key_data_contribution")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("key_onboarding_completed")
        val LANGUAGE = stringPreferencesKey("key_language")
        val GEMINI_API_KEY = stringPreferencesKey("key_gemini_api_key")
    }

    override val isDataContributionEnabled: Flow<Boolean> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it[Keys.DATA_CONTRIBUTION] ?: false }

    override val hasCompletedOnboarding: Flow<Boolean> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it[Keys.ONBOARDING_COMPLETED] ?: false }

    override val selectedLanguage: Flow<String> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it[Keys.LANGUAGE] ?: "en" }

    override val geminiApiKey: Flow<String> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it[Keys.GEMINI_API_KEY] ?: "" }

    override suspend fun setDataContributionEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DATA_CONTRIBUTION] = enabled }
    }

    override suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    override suspend fun setSelectedLanguage(languageCode: String) {
        dataStore.edit { it[Keys.LANGUAGE] = languageCode }
    }

    override suspend fun setGeminiApiKey(apiKey: String) {
        dataStore.edit { it[Keys.GEMINI_API_KEY] = apiKey.trim() }
    }

    override suspend fun getCategoryOverride(storeOrItemName: String): String? {
        return categoryOverrideDao.getOverride(storeOrItemName)
    }

    override suspend fun saveCategoryOverride(storeOrItemName: String, categoryName: String) {
        categoryOverrideDao.insertOverride(
            CategoryOverrideEntity(
                storeOrItemName = storeOrItemName,
                categoryName = categoryName,
                updatedAtTimestamp = System.currentTimeMillis()
            )
        )
    }

    override suspend fun clearAllOverrides() {
        categoryOverrideDao.clearAll()
    }
}
