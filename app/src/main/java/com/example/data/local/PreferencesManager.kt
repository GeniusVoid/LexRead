package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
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
    val customFonts: List<CustomFontRecord> = emptyList()
)

data class GroqSettings(
    val apiKey: String = "",
    val selectedModelId: String = DEFAULT_GROQ_MODEL,
    val customModelId: String = "",
    val useCustomModel: Boolean = false,
    val fetchedModels: List<String> = emptyList(),
    val includeHindiMeaning: Boolean = false
) {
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
        val GROQ_API_KEY = stringPreferencesKey("groq_api_key")
        val SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
        val CUSTOM_MODEL_ID = stringPreferencesKey("custom_model_id")
        val USE_CUSTOM_MODEL = booleanPreferencesKey("use_custom_model")
        val FETCHED_MODELS_JSON = stringPreferencesKey("fetched_models_json")
        val INCLUDE_HINDI = booleanPreferencesKey("include_hindi_meaning")
        val SAMPLE_SEEDED = booleanPreferencesKey("sample_seeded")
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
            customFonts = parseCustomFonts(prefs[Keys.CUSTOM_FONTS_JSON])
        )
    }

    val groqSettings: Flow<GroqSettings> = context.lexReadDataStore.data.map { prefs ->
        GroqSettings(
            apiKey = prefs[Keys.GROQ_API_KEY] ?: "",
            selectedModelId = prefs[Keys.SELECTED_MODEL_ID] ?: GroqSettings.DEFAULT_GROQ_MODEL,
            customModelId = prefs[Keys.CUSTOM_MODEL_ID] ?: "",
            useCustomModel = prefs[Keys.USE_CUSTOM_MODEL] ?: false,
            fetchedModels = parseStringList(prefs[Keys.FETCHED_MODELS_JSON]),
            includeHindiMeaning = prefs[Keys.INCLUDE_HINDI] ?: false
        )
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
        context.lexReadDataStore.edit { it[Keys.GROQ_API_KEY] = key.trim() }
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
}
