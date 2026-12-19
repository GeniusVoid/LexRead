package com.example.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.GroqSettings
import com.example.data.local.PreferencesManager
import com.example.data.remote.GroqApiClient
import com.example.data.remote.GroqResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val groqSettings: GroqSettings = GroqSettings(),
    val isTestingConnection: Boolean = false,
    val isRefreshingModels: Boolean = false,
    val connectionMessage: String? = null,
    val connectionOk: Boolean? = null
)

class SettingsViewModel(
    private val preferences: PreferencesManager,
    private val groqClient: GroqApiClient
) : ViewModel() {

    private val _isTesting = MutableStateFlow(false)
    private val _isRefreshing = MutableStateFlow(false)
    private val _connectionFeedback = MutableStateFlow<Pair<String, Boolean>?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.groqSettings,
        _isTesting,
        _isRefreshing,
        _connectionFeedback
    ) { groq, testing, refreshing, feedback ->
        SettingsUiState(
            groqSettings = groq,
            isTestingConnection = testing,
            isRefreshingModels = refreshing,
            connectionMessage = feedback?.first,
            connectionOk = feedback?.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun saveApiKey(key: String) {
        viewModelScope.launch {
            preferences.setGroqApiKey(key)
        }
    }

    fun selectModel(modelId: String) {
        viewModelScope.launch {
            preferences.setSelectedModelId(modelId)
        }
    }

    fun setCustomModelId(modelId: String) {
        viewModelScope.launch {
            preferences.setCustomModelId(modelId)
        }
    }

    fun setUseCustomModel(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setUseCustomModel(enabled)
        }
    }

    fun setIncludeHindiMeaning(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setIncludeHindiMeaning(enabled)
        }
    }

    fun testConnection(apiKeyOverride: String? = null) {
        viewModelScope.launch {
            val keyToUse = (apiKeyOverride ?: uiState.value.groqSettings.apiKey).trim()
            if (keyToUse.isNotEmpty() && apiKeyOverride != null) {
                preferences.setGroqApiKey(keyToUse)
            }
            _isTesting.value = true
            _connectionFeedback.value = null
            when (val result = groqClient.testConnection(keyToUse)) {
                is GroqResult.Success -> {
                    _connectionFeedback.value =
                        "Connected to Groq! ${result.data} live chat models available." to true
                }
                is GroqResult.Error -> {
                    _connectionFeedback.value = result.message to false
                }
            }
            _isTesting.value = false
        }
    }

    fun refreshAvailableModels(apiKeyOverride: String? = null) {
        viewModelScope.launch {
            val keyToUse = (apiKeyOverride ?: uiState.value.groqSettings.apiKey).trim()
            if (keyToUse.isNotEmpty() && apiKeyOverride != null) {
                preferences.setGroqApiKey(keyToUse)
            }
            _isRefreshing.value = true
            _connectionFeedback.value = null
            when (val result = groqClient.fetchAvailableModels(keyToUse)) {
                is GroqResult.Success -> {
                    preferences.setFetchedModels(result.data)
                    _connectionFeedback.value =
                        "Loaded ${result.data.size} live models from Groq." to true
                }
                is GroqResult.Error -> {
                    _connectionFeedback.value = result.message to false
                }
            }
            _isRefreshing.value = false
        }
    }

    class Factory(
        private val preferences: PreferencesManager,
        private val groqClient: GroqApiClient
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(preferences, groqClient) as T
        }
    }
}
