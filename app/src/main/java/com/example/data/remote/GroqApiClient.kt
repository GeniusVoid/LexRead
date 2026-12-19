package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class WordDefinitionResponse(
    val word: String,
    val partOfSpeech: String,
    val englishMeaning: String,
    val simpleHindiMeaning: String,
    val contextNote: String
)

sealed class GroqResult<out T> {
    data class Success<T>(val data: T) : GroqResult<T>()
    data class Error(val message: String, val isMissingKey: Boolean = false) : GroqResult<Nothing>()
}

class GroqApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun defineWord(
        apiKey: String,
        modelId: String,
        word: String,
        contextSentence: String,
        includeHindi: Boolean
    ): GroqResult<WordDefinitionResponse> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext GroqResult.Error(
                message = "No Groq API key saved yet. Add your key from console.groq.com/keys in the Settings tab.",
                isMissingKey = true
            )
        }

        val hindiRule = if (includeHindi) {
            "Provide a concise, everyday, easy-to-understand simple Hindi meaning in Devanagari script for \"simple_hindi_meaning\"."
        } else {
            "Set \"simple_hindi_meaning\" to an empty string \"\"."
        }

        val systemPrompt = "You are a concise contextual dictionary. Respond ONLY with a valid JSON object using keys: " +
            "\"word\", \"part_of_speech\", \"english_meaning\", \"simple_hindi_meaning\", \"context_note\". " +
            "Give a crisp meaning tailored to the sentence context. $hindiRule"

        val userPrompt = "Word: \"$word\"\nSentence: \"${contextSentence.ifBlank { word }}\""

        val payload = JSONObject().apply {
            put("model", modelId.trim())
            put("temperature", 0.2)
            put("response_format", JSONObject().put("type", "json_object"))
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            })
        }

        val request = Request.Builder()
            .url(CHAT_COMPLETIONS_URL)
            .addHeader("Authorization", "Bearer $cleanKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext GroqResult.Error(mapHttpError(response.code, bodyString))
                }
                val parsed = parseDefinitionJson(bodyString, word, includeHindi)
                if (parsed != null) {
                    GroqResult.Success(parsed)
                } else {
                    GroqResult.Error("The model returned an unexpected response format. Try another model or tap retry.")
                }
            }
        } catch (e: Exception) {
            GroqResult.Error(mapNetworkError(e))
        }
    }

    suspend fun fetchAvailableModels(apiKey: String): GroqResult<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext GroqResult.Error(
                message = "Paste your Groq API key first to load live models.",
                isMissingKey = true
            )
        }

        val request = Request.Builder()
            .url(MODELS_URL)
            .addHeader("Authorization", "Bearer $cleanKey")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext GroqResult.Error(mapHttpError(response.code, bodyString))
                }
                val root = JSONObject(bodyString)
                val data = root.optJSONArray("data") ?: JSONArray()
                val excludedTokens = listOf(
                    "whisper", "guard", "audio", "tts", "playai",
                    "orpheus", "moderation", "safeguard", "embed"
                )
                val models = buildList {
                    for (i in 0 until data.length()) {
                        val id = data.optJSONObject(i)?.optString("id").orEmpty().trim()
                        val lower = id.lowercase()
                        if (id.isNotBlank() && excludedTokens.none { lower.contains(it) }) {
                            add(id)
                        }
                    }
                }.distinct().sorted()

                if (models.isEmpty()) {
                    GroqResult.Error("Connected to Groq, but no compatible chat models were returned.")
                } else {
                    GroqResult.Success(models)
                }
            }
        } catch (e: Exception) {
            GroqResult.Error(mapNetworkError(e))
        }
    }

    suspend fun testConnection(apiKey: String): GroqResult<Int> {
        return when (val result = fetchAvailableModels(apiKey)) {
            is GroqResult.Success -> GroqResult.Success(result.data.size)
            is GroqResult.Error -> result
        }
    }

    private fun parseDefinitionJson(
        responseBody: String,
        fallbackWord: String,
        includeHindi: Boolean
    ): WordDefinitionResponse? {
        return runCatching {
            val root = JSONObject(responseBody)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val contentRaw = choices.getJSONObject(0)
                .getJSONObject("message")
                .optString("content")
                .trim()

            // Strip optional markdown code fences defensively if a model wraps JSON.
            val cleanedJson = contentRaw
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val obj = JSONObject(cleanedJson)
            val english = obj.optString("english_meaning").trim()
            if (english.isBlank()) return null

            WordDefinitionResponse(
                word = obj.optString("word").trim().ifBlank { fallbackWord },
                partOfSpeech = obj.optString("part_of_speech").trim().ifBlank { "term" },
                englishMeaning = english,
                simpleHindiMeaning = if (includeHindi) obj.optString("simple_hindi_meaning").trim() else "",
                contextNote = obj.optString("context_note").trim()
            )
        }.getOrNull()
    }

    private fun mapHttpError(code: Int, body: String): String {
        val apiError = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")

        return when (code) {
            401 -> "Invalid or revoked Groq API key (401). Double-check your gsk_ key in Settings."
            403 -> "Access denied by Groq API (403). Verify your API key permissions."
            429 -> "Rate limit reached (429). Please wait a few seconds and try again."
            404 -> if (apiError.isNotBlank()) "Model unavailable: $apiError" else "Selected model was not found (404). Try refreshing models in Settings."
            in 500..599 -> "Groq service is temporarily unavailable ($code). Please try again shortly."
            else -> if (apiError.isNotBlank()) "Groq API error ($code): $apiError" else "Request failed with HTTP $code."
        }
    }

    private fun mapNetworkError(error: Exception): String {
        return when (error) {
            is UnknownHostException, is ConnectException ->
                "You appear to be offline. Cached definitions still work, and online lookups will resume when connected."
            is SocketTimeoutException ->
                "Connection to Groq timed out. Check your internet signal and try again."
            is IOException ->
                "Network error while contacting Groq: ${error.localizedMessage ?: "unable to connect"}"
            else ->
                "Unexpected error: ${error.localizedMessage ?: "please try again"}"
        }
    }

    companion object {
        const val CHAT_COMPLETIONS_URL = "https://api.groq.com/openai/v1/chat/completions"
        const val MODELS_URL = "https://api.groq.com/openai/v1/models"
    }
}
