package com.billguard.app.presentation.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.billguard.app.domain.repo.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val _isContributionConsentChecked = MutableStateFlow(false)
    val isContributionConsentChecked = _isContributionConsentChecked.asStateFlow()

    fun onConsentToggled(enabled: Boolean) {
        _isContributionConsentChecked.value = enabled
    }

    fun completeOnboarding(onSuccess: () -> Unit) {
        viewModelScope.launch {
            userPreferencesRepository.setDataContributionEnabled(_isContributionConsentChecked.value)
            userPreferencesRepository.setOnboardingCompleted(true)
            onSuccess()
        }
    }
}
