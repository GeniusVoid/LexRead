package com.example.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupFolderManager
import com.example.data.local.BackupSettings
import com.example.data.local.GroqSettings
import com.example.data.local.PreferencesManager
import com.example.data.local.ReaderSettings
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
    val readerSettings: ReaderSettings = ReaderSettings(),
    val backupSettings: BackupSettings = BackupSettings(),
    val isTestingConnection: Boolean = false,
    val testingKey: String? = null,
    val isRefreshingModels: Boolean = false,
    val isBackingUp: Boolean = false,
    val isRestoring: Boolean = false,
    val connectionMessage: String? = null,
    val connectionOk: Boolean? = null,
    val backupMessage: String? = null,
    val backupOk: Boolean? = null
)

class SettingsViewModel(
    private val preferences: PreferencesManager,
    private val groqClient: GroqApiClient,
    private val backupManager: BackupFolderManager
) : ViewModel() {

    private val _isTesting = MutableStateFlow(false)
    private val _testingKey = MutableStateFlow<String?>(null)
    private val _isRefreshing = MutableStateFlow(false)
    private val _isBackingUp = MutableStateFlow(false)
    private val _isRestoring = MutableStateFlow(false)
    private val _connectionFeedback = MutableStateFlow<Pair<String, Boolean>?>(null)
    private val _backupFeedback = MutableStateFlow<Pair<String, Boolean>?>(null)

    private data class BusyFlags(
        val testing: Boolean,
        val testingKey: String?,
        val refreshing: Boolean,
        val backingUp: Boolean,
        val restoring: Boolean
    )

    private val busyFlow = combine(
        _isTesting,
        _testingKey,
        _isRefreshing,
        _isBackingUp,
        _isRestoring
    ) { testing, testingKey, refreshing, backingUp, restoring ->
        BusyFlags(testing, testingKey, refreshing, backingUp, restoring)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.groqSettings,
        preferences.readerSettings,
        preferences.backupSettings,
        busyFlow,
        combine(_connectionFeedback, _backupFeedback) { c, b -> c to b }
    ) { groq, reader, backup, busy, (connFb, backupFb) ->
        SettingsUiState(
            groqSettings = groq,
            readerSettings = reader,
            backupSettings = backup,
            isTestingConnection = busy.testing,
            testingKey = busy.testingKey,
            isRefreshingModels = busy.refreshing,
            isBackingUp = busy.backingUp,
            isRestoring = busy.restoring,
            connectionMessage = connFb?.first,
            connectionOk = connFb?.second,
            backupMessage = backupFb?.first,
            backupOk = backupFb?.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    // ----- Multi-API Key management -----
    fun addApiKey(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            preferences.addGroqApiKey(clean)
            backupManager.scheduleAutoBackup()
            _connectionFeedback.value = "API key saved." to true
        }
    }

    fun removeApiKey(key: String) {
        viewModelScope.launch {
            preferences.removeGroqApiKey(key)
            backupManager.scheduleAutoBackup()
        }
    }

    fun moveKeyToPrimary(key: String) {
        viewModelScope.launch {
            preferences.moveGroqApiKeyToPrimary(key)
            backupManager.scheduleAutoBackup()
            _connectionFeedback.value = "Moved key to Primary slot." to true
        }
    }

    fun testSingleKey(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            _isTesting.value = true
            _testingKey.value = clean
            _connectionFeedback.value = null
            when (val result = groqClient.testSingleKey(clean)) {
                is GroqResult.Success -> {
                    _connectionFeedback.value =
                        "Key works! ${result.data} live chat models available." to true
                }
                is GroqResult.Error -> {
                    _connectionFeedback.value = result.message to false
                }
            }
            _testingKey.value = null
            _isTesting.value = false
        }
    }

    fun testAllKeys() {
        viewModelScope.launch {
            val keys = uiState.value.groqSettings.activeKeys
            if (keys.isEmpty()) {
                _connectionFeedback.value = "Add at least one Groq API key first." to false
                return@launch
            }
            _isTesting.value = true
            _connectionFeedback.value = null
            when (val result = groqClient.fetchAvailableModelsWithFailover(keys)) {
                is GroqResult.Success -> {
                    _connectionFeedback.value =
                        "Connected! ${result.data.size} live chat models available." to true
                }
                is GroqResult.Error -> {
                    _connectionFeedback.value = result.message to false
                }
            }
            _isTesting.value = false
        }
    }

    fun refreshAvailableModels() {
        viewModelScope.launch {
            val keys = uiState.value.groqSettings.activeKeys
            _isRefreshing.value = true
            _connectionFeedback.value = null
            when (val result = groqClient.fetchAvailableModelsWithFailover(keys)) {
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

    // ----- Model & Dictionary Preferences -----
    fun selectModel(modelId: String) {
        viewModelScope.launch {
            preferences.setSelectedModelId(modelId)
            backupManager.scheduleAutoBackup()
        }
    }

    fun setCustomModelId(modelId: String) {
        viewModelScope.launch {
            preferences.setCustomModelId(modelId)
            backupManager.scheduleAutoBackup(debounceMs = 2500L)
        }
    }

    fun setUseCustomModel(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setUseCustomModel(enabled)
            backupManager.scheduleAutoBackup()
        }
    }

    fun setIncludeHindiMeaning(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setIncludeHindiMeaning(enabled)
            backupManager.scheduleAutoBackup()
        }
    }

    fun setCustomSystemPrompt(prompt: String) {
        viewModelScope.launch {
            preferences.setCustomSystemPrompt(prompt)
            backupManager.scheduleAutoBackup(debounceMs = 2500L)
        }
    }

    fun resetSystemPrompt() {
        viewModelScope.launch {
            preferences.setCustomSystemPrompt("")
            backupManager.scheduleAutoBackup()
        }
    }

    // ----- Reader Interaction Preferences -----
    fun setHoldToDefineMs(ms: Int) {
        viewModelScope.launch {
            preferences.setHoldToDefineMs(ms)
            backupManager.scheduleAutoBackup(debounceMs = 2000L)
        }
    }

    fun setHighlightSavedWords(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setHighlightSavedWords(enabled)
            backupManager.scheduleAutoBackup()
        }
    }

    // ----- Backup & Restore Folder -----
    fun setIncludeApiKeysInBackup(include: Boolean) {
        viewModelScope.launch {
            preferences.setIncludeApiKeysInBackup(include)
            backupManager.scheduleAutoBackup()
        }
    }

    fun onBackupFolderSelected(context: Context, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            preferences.setBackupFolderUri(uri.toString())
            _backupFeedback.value = null
            if (backupManager.hasExistingBackup(uri)) {
                _isRestoring.value = true
                backupManager.restoreAll(uri).onSuccess { s ->
                    _backupFeedback.value =
                        "Existing backup detected & restored: ${s.booksRestored} books, ${s.vocabRestored} words, ${s.notesRestored} notes." to true
                }.onFailure { err ->
                    _backupFeedback.value = (err.localizedMessage ?: "Auto-restore failed.") to false
                }
                _isRestoring.value = false
            } else {
                _isBackingUp.value = true
                backupManager.backupAll(uri).onSuccess { s ->
                    _backupFeedback.value =
                        "Folder connected & backed up: ${s.booksCount} books, ${s.vocabCount} words, ${s.notesCount} notes." to true
                }.onFailure { err ->
                    _backupFeedback.value = (err.localizedMessage ?: "Initial backup failed.") to false
                }
                _isBackingUp.value = false
            }
        }
    }

    fun backupNow() {
        viewModelScope.launch {
            _isBackingUp.value = true
            _backupFeedback.value = null
            backupManager.backupAll().onSuccess { s ->
                _backupFeedback.value =
                    "Backed up ${s.booksCount} books, ${s.vocabCount} words, and ${s.notesCount} notes." to true
            }.onFailure { err ->
                _backupFeedback.value = (err.localizedMessage ?: "Backup failed.") to false
            }
            _isBackingUp.value = false
        }
    }

    fun restoreNow() {
        viewModelScope.launch {
            _isRestoring.value = true
            _backupFeedback.value = null
            backupManager.restoreAll().onSuccess { s ->
                val settingsNote = if (s.settingsRestored) ", settings restored" else ""
                _backupFeedback.value =
                    "Restored ${s.booksRestored} books, ${s.vocabRestored} new words, ${s.notesRestored} new notes$settingsNote." to true
            }.onFailure { err ->
                _backupFeedback.value = (err.localizedMessage ?: "Restore failed.") to false
            }
            _isRestoring.value = false
        }
    }

    class Factory(
        private val preferences: PreferencesManager,
        private val groqClient: GroqApiClient,
        private val backupManager: BackupFolderManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(preferences, groqClient, backupManager) as T
        }
    }
}
