package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.lexReadDataStore: DataStore<Preferences> by preferencesDataStore(name = "lexread_prefs")

enum class ReaderThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SEPIA("Sepia"),
    AMOLED("AMOLED")
}

data class CustomFontRecord(
    val displayName: String,
    val fileName: String
)

data class ReaderSettings(
    val themeMode: ReaderThemeMode = ReaderThemeMode.LIGHT,
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.55f,
    val horizontalMarginDp: Float = 22f,
    val selectedFontKey: String = "serif",
    val customFonts: List<CustomFontRecord> = emptyList(),
    val highlightSavedWords: Boolean = true,
    val holdToDefineMs: Int = DEFAULT_HOLD_MS
) {
    companion object {
        const val DEFAULT_HOLD_MS = 1000
        const val MIN_HOLD_MS = 300
        const val MAX_HOLD_MS = 2500
    }
}

data class BackupSettings(
    val folderUri: String = "",
    val promptShown: Boolean = false,
    val includeApiKeysInBackup: Boolean = true,
    val lastBackupAt: Long = 0L
)

data class SavedPracticeSession(
    val mode: String, // "FLASHCARDS" or "FILL_BLANK"
    val wordIds: List<Long>,
    val currentIndex: Int,
    val missedIds: List<Long>,
    val label: String = "",
    val updatedAt: Long = 0L
)

data class GroqSettings(
    val apiKey: String = "", // Legacy primary key mirrored from apiKeys.firstOrNull()
    val apiKeys: List<String> = emptyList(),
    val selectedModelId: String = DEFAULT_GROQ_MODEL,
    val customModelId: String = "",
    val useCustomModel: Boolean = false,
    val fetchedModels: List<String> = emptyList(),
    val includeHindiMeaning: Boolean = false,
    val customSystemPrompt: String = ""
) {
    val activeKeys: List<String>
        get() = buildList {
            apiKeys.forEach { k ->
                val clean = k.trim()
                if (clean.isNotEmpty() && !contains(clean)) add(clean)
            }
            val legacy = apiKey.trim()
            if (legacy.isNotEmpty() && !contains(legacy)) add(0, legacy)
        }

    val activeModelId: String
        get() = if (useCustomModel && customModelId.isNotBlank()) {
            customModelId.trim()
        } else {
            selectedModelId.ifBlank { DEFAULT_GROQ_MODEL }
        }

    companion object {
        const val DEFAULT_GROQ_MODEL = "openai/gpt-oss-20b"
        val PRESET_MODELS = listOf(
            "openai/gpt-oss-20b",
            "openai/gpt-oss-120b",
            "qwen/qwen3.8-27b"
        )
        const val DEFAULT_SYSTEM_PROMPT =
            "You are a precise contextual dictionary. Respond ONLY with a valid JSON object with keys: " +
                "\"word\", \"part_of_speech\", \"general_meaning\", \"context_meaning\", \"simple_hindi_meaning\", \"context_note\". " +
                "For \"general_meaning\", give the standard standalone dictionary meaning of the word. " +
                "For \"context_meaning\", give its exact meaning as used in this specific sentence. " +
                "For \"context_note\", briefly explain the nuance or shift between the general meaning and how the sentence uses it."
    }
}

class PreferencesManager(private val context: Context) {

    private object Keys {
        val READER_THEME = stringPreferencesKey("reader_theme")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT = floatPreferencesKey("line_height")
        val HORIZONTAL_MARGIN = floatPreferencesKey("horizontal_margin")
        val SELECTED_FONT = stringPreferencesKey("selected_font")
        val CUSTOM_FONTS_JSON = stringPreferencesKey("custom_fonts_json")
        val HIGHLIGHT_SAVED_WORDS = booleanPreferencesKey("highlight_saved_words")
        val HOLD_TO_DEFINE_MS = intPreferencesKey("hold_to_define_ms")
        val GROQ_API_KEY = stringPreferencesKey("groq_api_key")
        val GROQ_API_KEYS_JSON = stringPreferencesKey("groq_api_keys_json")
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
        val CUSTOM_MODEL_ID = stringPreferencesKey("custom_model_id")
        val USE_CUSTOM_MODEL = booleanPreferencesKey("use_custom_model")
        val FETCHED_MODELS_JSON = stringPreferencesKey("fetched_models_json")
        val INCLUDE_HINDI = booleanPreferencesKey("include_hindi_meaning")
        val CUSTOM_SYSTEM_PROMPT = stringPreferencesKey("custom_system_prompt")
        val SAMPLE_SEEDED = booleanPreferencesKey("sample_seeded")
        val BOOK_PDF_MODES_JSON = stringPreferencesKey("book_pdf_modes_json")
        val BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val BACKUP_PROMPT_SHOWN = booleanPreferencesKey("backup_prompt_shown")
        val BACKUP_INCLUDE_KEYS = booleanPreferencesKey("backup_include_keys")
        val BACKUP_LAST_AT = longPreferencesKey("backup_last_at")
        val PRACTICE_BATCH_SIZE = intPreferencesKey("practice_batch_size")
        val SAVED_PRACTICE_SESSION_JSON = stringPreferencesKey("saved_practice_session_json")
        val FLASHCARD_REQUEUE_MISSED = booleanPreferencesKey("flashcard_requeue_missed")
    }

    val readerSettings: Flow<ReaderSettings> = context.lexReadDataStore.data.map { prefs ->
        val theme = prefs[Keys.READER_THEME]?.let { name ->
            ReaderThemeMode.entries.firstOrNull { it.name == name }
        } ?: ReaderThemeMode.LIGHT
        ReaderSettings(
            themeMode = theme,
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 18f).coerceIn(12f, 32f),
            lineHeightMultiplier = (prefs[Keys.LINE_HEIGHT] ?: 1.55f).coerceIn(1.1f, 2.2f),
            horizontalMarginDp = (prefs[Keys.HORIZONTAL_MARGIN] ?: 22f).coerceIn(8f, 40f),
            selectedFontKey = prefs[Keys.SELECTED_FONT] ?: "serif",
            customFonts = parseCustomFonts(prefs[Keys.CUSTOM_FONTS_JSON]),
            highlightSavedWords = prefs[Keys.HIGHLIGHT_SAVED_WORDS] ?: true,
            holdToDefineMs = (prefs[Keys.HOLD_TO_DEFINE_MS] ?: ReaderSettings.DEFAULT_HOLD_MS)
                .coerceIn(ReaderSettings.MIN_HOLD_MS, ReaderSettings.MAX_HOLD_MS)
        )
    }

    val groqSettings: Flow<GroqSettings> = context.lexReadDataStore.data.map { prefs ->
        val legacyKey = prefs[Keys.GROQ_API_KEY]?.trim().orEmpty()
        val storedList = parseStringList(prefs[Keys.GROQ_API_KEYS_JSON])
        val mergedKeys = buildList {
            storedList.forEach { k ->
                val clean = k.trim()
                if (clean.isNotEmpty() && !contains(clean)) add(clean)
            }
            if (legacyKey.isNotEmpty() && !contains(legacyKey)) add(0, legacyKey)
        }
        GroqSettings(
            apiKey = mergedKeys.firstOrNull().orEmpty(),
            apiKeys = mergedKeys,
            selectedModelId = prefs[Keys.SELECTED_MODEL_ID] ?: GroqSettings.DEFAULT_GROQ_MODEL,
            customModelId = prefs[Keys.CUSTOM_MODEL_ID] ?: "",
            useCustomModel = prefs[Keys.USE_CUSTOM_MODEL] ?: false,
            fetchedModels = parseStringList(prefs[Keys.FETCHED_MODELS_JSON]),
            includeHindiMeaning = prefs[Keys.INCLUDE_HINDI] ?: false,
            customSystemPrompt = prefs[Keys.CUSTOM_SYSTEM_PROMPT] ?: ""
        )
    }

    val backupSettings: Flow<BackupSettings> = context.lexReadDataStore.data.map { prefs ->
        BackupSettings(
            folderUri = prefs[Keys.BACKUP_FOLDER_URI].orEmpty(),
            promptShown = prefs[Keys.BACKUP_PROMPT_SHOWN] ?: false,
            includeApiKeysInBackup = prefs[Keys.BACKUP_INCLUDE_KEYS] ?: true,
            lastBackupAt = prefs[Keys.BACKUP_LAST_AT] ?: 0L
        )
    }

    val practiceBatchSize: Flow<Int> = context.lexReadDataStore.data.map { prefs ->
        prefs[Keys.PRACTICE_BATCH_SIZE] ?: 20
    }

    val flashcardRequeueMissed: Flow<Boolean> = context.lexReadDataStore.data.map { prefs ->
        prefs[Keys.FLASHCARD_REQUEUE_MISSED] ?: false
    }

    val savedPracticeSession: Flow<SavedPracticeSession?> = context.lexReadDataStore.data.map { prefs ->
        parseSavedSession(prefs[Keys.SAVED_PRACTICE_SESSION_JSON])
    }

    suspend fun getSampleSeeded(): Boolean {
        return context.lexReadDataStore.data.first()[Keys.SAMPLE_SEEDED] ?: false
    }

    suspend fun setSampleSeeded(seeded: Boolean) {
        context.lexReadDataStore.edit { it[Keys.SAMPLE_SEEDED] = seeded }
    }

    suspend fun setReaderTheme(theme: ReaderThemeMode) {
        context.lexReadDataStore.edit { it[Keys.READER_THEME] = theme.name }
    }

    suspend fun setFontSize(sizeSp: Float) {
        context.lexReadDataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(12f, 32f) }
    }

    suspend fun setLineHeight(multiplier: Float) {
        context.lexReadDataStore.edit { it[Keys.LINE_HEIGHT] = multiplier.coerceIn(1.1f, 2.2f) }
    }

    suspend fun setHorizontalMargin(marginDp: Float) {
        context.lexReadDataStore.edit { it[Keys.HORIZONTAL_MARGIN] = marginDp.coerceIn(8f, 40f) }
    }

    suspend fun setSelectedFontKey(fontKey: String) {
        context.lexReadDataStore.edit { it[Keys.SELECTED_FONT] = fontKey }
    }

    suspend fun setHighlightSavedWords(enabled: Boolean) {
        context.lexReadDataStore.edit { it[Keys.HIGHLIGHT_SAVED_WORDS] = enabled }
    }

    suspend fun setHoldToDefineMs(ms: Int) {
        context.lexReadDataStore.edit {
            it[Keys.HOLD_TO_DEFINE_MS] = ms.coerceIn(ReaderSettings.MIN_HOLD_MS, ReaderSettings.MAX_HOLD_MS)
        }
    }

    suspend fun addCustomFont(record: CustomFontRecord) {
        context.lexReadDataStore.edit { prefs ->
            val current = parseCustomFonts(prefs[Keys.CUSTOM_FONTS_JSON]).toMutableList()
            current.removeAll { it.fileName == record.fileName }
            current.add(record)
            val arr = JSONArray()
            current.forEach { font ->
                arr.put(JSONObject().apply {
                    put("name", font.displayName)
                    put("file", font.fileName)
                })
            }
            prefs[Keys.CUSTOM_FONTS_JSON] = arr.toString()
            prefs[Keys.SELECTED_FONT] = "custom:${record.fileName}"
        }
    }

    suspend fun removeCustomFont(fileName: String) {
        context.lexReadDataStore.edit { prefs ->
            val current = parseCustomFonts(prefs[Keys.CUSTOM_FONTS_JSON])
                .filterNot { it.fileName == fileName }
            val arr = JSONArray()
            current.forEach { font ->
                arr.put(JSONObject().apply {
                    put("name", font.displayName)
                    put("file", font.fileName)
                })
            }
            prefs[Keys.CUSTOM_FONTS_JSON] = arr.toString()
            if (prefs[Keys.SELECTED_FONT] == "custom:$fileName") {
                prefs[Keys.SELECTED_FONT] = "serif"
            }
        }
    }

    suspend fun setGroqApiKey(key: String) {
        val clean = key.trim()
        context.lexReadDataStore.edit { prefs ->
            val existing = parseStringList(prefs[Keys.GROQ_API_KEYS_JSON]).toMutableList()
            if (clean.isEmpty()) {
                if (existing.isNotEmpty()) existing.removeAt(0)
            } else {
                existing.remove(clean)
                existing.add(0, clean)
            }
            writeApiKeys(prefs, existing)
        }
    }

    suspend fun addGroqApiKey(key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return
        context.lexReadDataStore.edit { prefs ->
            val existing = mergeKeys(prefs)
            if (!existing.contains(clean)) {
                existing.add(clean)
                writeApiKeys(prefs, existing)
            }
        }
    }

    suspend fun removeGroqApiKey(key: String) {
        val clean = key.trim()
        context.lexReadDataStore.edit { prefs ->
            val existing = mergeKeys(prefs).filterNot { it == clean }
            writeApiKeys(prefs, existing)
        }
    }

    suspend fun moveGroqApiKeyToPrimary(key: String) {
        val clean = key.trim()
        context.lexReadDataStore.edit { prefs ->
            val existing = mergeKeys(prefs)
            if (existing.remove(clean)) {
                existing.add(0, clean)
                writeApiKeys(prefs, existing)
            }
        }
    }

    suspend fun replaceAllGroqApiKeys(keys: List<String>) {
        val cleaned = keys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        context.lexReadDataStore.edit { prefs ->
            writeApiKeys(prefs, cleaned)
        }
    }

    private fun mergeKeys(prefs: Preferences): MutableList<String> {
        val list = parseStringList(prefs[Keys.GROQ_API_KEYS_JSON]).toMutableList()
        val legacy = prefs[Keys.GROQ_API_KEY]?.trim().orEmpty()
        if (legacy.isNotEmpty() && !list.contains(legacy)) list.add(0, legacy)
        return list
    }

    private fun writeApiKeys(prefs: androidx.datastore.preferences.core.MutablePreferences, keys: List<String>) {
        val arr = JSONArray()
        keys.forEach { arr.put(it) }
        prefs[Keys.GROQ_API_KEYS_JSON] = arr.toString()
        prefs[Keys.GROQ_API_KEY] = keys.firstOrNull().orEmpty()
    }

    suspend fun setSelectedModelId(modelId: String) {
        context.lexReadDataStore.edit {
            it[Keys.SELECTED_MODEL_ID] = modelId
            it[Keys.USE_CUSTOM_MODEL] = false
        }
    }

    suspend fun setCustomModelId(modelId: String) {
        context.lexReadDataStore.edit { it[Keys.CUSTOM_MODEL_ID] = modelId.trim() }
    }

    suspend fun setUseCustomModel(enabled: Boolean) {
        context.lexReadDataStore.edit { it[Keys.USE_CUSTOM_MODEL] = enabled }
    }

    suspend fun setFetchedModels(models: List<String>) {
        context.lexReadDataStore.edit { prefs ->
            val arr = JSONArray()
            models.forEach { arr.put(it) }
            prefs[Keys.FETCHED_MODELS_JSON] = arr.toString()
        }
    }

    suspend fun setIncludeHindiMeaning(enabled: Boolean) {
        context.lexReadDataStore.edit { it[Keys.INCLUDE_HINDI] = enabled }
    }

    suspend fun setCustomSystemPrompt(prompt: String) {
        context.lexReadDataStore.edit { it[Keys.CUSTOM_SYSTEM_PROMPT] = prompt }
    }

    suspend fun setBackupFolderUri(uri: String) {
        context.lexReadDataStore.edit {
            it[Keys.BACKUP_FOLDER_URI] = uri
            it[Keys.BACKUP_PROMPT_SHOWN] = true
        }
    }

    suspend fun setBackupPromptShown(shown: Boolean) {
        context.lexReadDataStore.edit { it[Keys.BACKUP_PROMPT_SHOWN] = shown }
    }

    suspend fun setIncludeApiKeysInBackup(include: Boolean) {
        context.lexReadDataStore.edit { it[Keys.BACKUP_INCLUDE_KEYS] = include }
    }

    suspend fun setLastBackupAt(timestamp: Long) {
        context.lexReadDataStore.edit { it[Keys.BACKUP_LAST_AT] = timestamp }
    }

    suspend fun setPracticeBatchSize(size: Int) {
        context.lexReadDataStore.edit { it[Keys.PRACTICE_BATCH_SIZE] = size }
    }

    suspend fun setFlashcardRequeueMissed(enabled: Boolean) {
        context.lexReadDataStore.edit { it[Keys.FLASHCARD_REQUEUE_MISSED] = enabled }
    }

    suspend fun savePracticeSession(session: SavedPracticeSession) {
        val obj = JSONObject().apply {
            put("mode", session.mode)
            put("currentIndex", session.currentIndex)
            put("label", session.label)
            put("updatedAt", session.updatedAt)
            put("wordIds", JSONArray().apply { session.wordIds.forEach { put(it) } })
            put("missedIds", JSONArray().apply { session.missedIds.forEach { put(it) } })
        }
        context.lexReadDataStore.edit { it[Keys.SAVED_PRACTICE_SESSION_JSON] = obj.toString() }
    }

    suspend fun clearPracticeSession() {
        context.lexReadDataStore.edit { it.remove(Keys.SAVED_PRACTICE_SESSION_JSON) }
    }

    suspend fun exportSettingsJson(includeApiKeys: Boolean): JSONObject {
        val reader = readerSettings.first()
        val groq = groqSettings.first()
        return JSONObject().apply {
            put("readerTheme", reader.themeMode.name)
            put("fontSizeSp", reader.fontSizeSp.toDouble())
            put("lineHeightMultiplier", reader.lineHeightMultiplier.toDouble())
            put("horizontalMarginDp", reader.horizontalMarginDp.toDouble())
            put("selectedFontKey", reader.selectedFontKey)
            put("highlightSavedWords", reader.highlightSavedWords)
            put("holdToDefineMs", reader.holdToDefineMs)
            put("selectedModelId", groq.selectedModelId)
            put("customModelId", groq.customModelId)
            put("useCustomModel", groq.useCustomModel)
            put("includeHindiMeaning", groq.includeHindiMeaning)
            put("customSystemPrompt", groq.customSystemPrompt)
            if (includeApiKeys) {
                val arr = JSONArray()
                groq.activeKeys.forEach { arr.put(it) }
                put("apiKeys", arr)
            }
        }
    }

    suspend fun importSettingsJson(obj: JSONObject) {
        context.lexReadDataStore.edit { prefs ->
            obj.optString("readerTheme").takeIf { it.isNotBlank() }?.let { themeName ->
                if (ReaderThemeMode.entries.any { it.name == themeName }) {
                    prefs[Keys.READER_THEME] = themeName
                }
            }
            if (obj.has("fontSizeSp")) {
                prefs[Keys.FONT_SIZE_SP] = obj.optDouble("fontSizeSp", 18.0).toFloat().coerceIn(12f, 32f)
            }
            if (obj.has("lineHeightMultiplier")) {
                prefs[Keys.LINE_HEIGHT] = obj.optDouble("lineHeightMultiplier", 1.55).toFloat().coerceIn(1.1f, 2.2f)
            }
            if (obj.has("horizontalMarginDp")) {
                prefs[Keys.HORIZONTAL_MARGIN] = obj.optDouble("horizontalMarginDp", 22.0).toFloat().coerceIn(8f, 40f)
            }
            obj.optString("selectedFontKey").takeIf { it.isNotBlank() && !it.startsWith("custom:") }?.let {
                prefs[Keys.SELECTED_FONT] = it
            }
            if (obj.has("highlightSavedWords")) {
                prefs[Keys.HIGHLIGHT_SAVED_WORDS] = obj.optBoolean("highlightSavedWords", true)
            }
            if (obj.has("holdToDefineMs")) {
                prefs[Keys.HOLD_TO_DEFINE_MS] = obj.optInt("holdToDefineMs", ReaderSettings.DEFAULT_HOLD_MS)
                    .coerceIn(ReaderSettings.MIN_HOLD_MS, ReaderSettings.MAX_HOLD_MS)
            }
            obj.optString("selectedModelId").takeIf { it.isNotBlank() }?.let {
                prefs[Keys.SELECTED_MODEL_ID] = it
            }
            if (obj.has("customModelId")) {
                prefs[Keys.CUSTOM_MODEL_ID] = obj.optString("customModelId")
            }
            if (obj.has("useCustomModel")) {
                prefs[Keys.USE_CUSTOM_MODEL] = obj.optBoolean("useCustomModel", false)
            }
            if (obj.has("includeHindiMeaning")) {
                prefs[Keys.INCLUDE_HINDI] = obj.optBoolean("includeHindiMeaning", false)
            }
            if (obj.has("customSystemPrompt")) {
                prefs[Keys.CUSTOM_SYSTEM_PROMPT] = obj.optString("customSystemPrompt")
            }
            obj.optJSONArray("apiKeys")?.let { arr ->
                val keys = buildList {
                    for (i in 0 until arr.length()) {
                        val k = arr.optString(i).trim()
                        if (k.isNotEmpty() && !contains(k)) add(k)
                    }
                }
                if (keys.isNotEmpty()) {
                    writeApiKeys(prefs, keys)
                }
            }
        }
    }

    suspend fun getBookPdfOriginalMode(bookId: Long): Boolean {
        val raw = context.lexReadDataStore.data.first()[Keys.BOOK_PDF_MODES_JSON] ?: return false
        return runCatching { JSONObject(raw).optBoolean(bookId.toString(), false) }.getOrDefault(false)
    }

    suspend fun setBookPdfOriginalMode(bookId: Long, isOriginal: Boolean) {
        context.lexReadDataStore.edit { prefs ->
            val obj = runCatching {
                JSONObject(prefs[Keys.BOOK_PDF_MODES_JSON] ?: "{}")
            }.getOrDefault(JSONObject())
            obj.put(bookId.toString(), isOriginal)
            prefs[Keys.BOOK_PDF_MODES_JSON] = obj.toString()
        }
    }

    suspend fun removeBookState(bookId: Long) {
        context.lexReadDataStore.edit { prefs ->
            val raw = prefs[Keys.BOOK_PDF_MODES_JSON] ?: return@edit
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return@edit
            if (obj.has(bookId.toString())) {
                obj.remove(bookId.toString())
                prefs[Keys.BOOK_PDF_MODES_JSON] = obj.toString()
            }
        }
    }

    private fun parseCustomFonts(json: String?): List<CustomFontRecord> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name")
                    val file = obj.optString("file")
                    if (name.isNotBlank() && file.isNotBlank()) {
                        add(CustomFontRecord(name, file))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i)
                    if (item.isNotBlank()) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseSavedSession(json: String?): SavedPracticeSession? {
        if (json.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(json)
            val mode = obj.optString("mode")
            if (mode.isBlank()) return null
            val wordArr = obj.optJSONArray("wordIds") ?: return null
            val wordIds = buildList {
                for (i in 0 until wordArr.length()) add(wordArr.optLong(i))
            }.filter { it > 0L }
            if (wordIds.isEmpty()) return null
            val missedArr = obj.optJSONArray("missedIds")
            val missedIds = if (missedArr != null) {
                buildList {
                    for (i in 0 until missedArr.length()) add(missedArr.optLong(i))
                }.filter { it > 0L }
            } else emptyList()
            SavedPracticeSession(
                mode = mode,
                wordIds = wordIds,
                currentIndex = obj.optInt("currentIndex", 0).coerceIn(0, wordIds.lastIndex),
                missedIds = missedIds,
                label = obj.optString("label", ""),
                updatedAt = obj.optLong("updatedAt", 0L)
            )
        }.getOrNull()
    }
}
