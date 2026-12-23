package com.example.data.remote

import com.example.data.local.GroqSettings
import com.example.data.local.VocabEntity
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
    val generalMeaning: String,
    val contextMeaning: String,
    val simpleHindiMeaning: String,
    val contextNote: String,
    val usedKeyIndex: Int = 0
) {
    // Convenience alias kept for places displaying contextual meaning
    val englishMeaning: String get() = contextMeaning
}

data class MemoryHookResponse(
    val mnemonic: String,
    val etymology: String,
    val synonymsNuance: List<String>,
    val misuseTrap: String,
    val exampleSentences: List<String>,
    val usedKeyIndex: Int = 0
)

data class StoryWeaverResponse(
    val title: String,
    val story: String,
    val question: String,
    val answer: String,
    val usedKeyIndex: Int = 0
)

data class SentenceEvalResponse(
    val score: Int,
    val verdict: String,
    val feedback: String,
    val nuanceTip: String,
    val upgradedSentence: String,
    val usedKeyIndex: Int = 0
)

data class QuizItemResponse(
    val word: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class NuanceQuizResponse(
    val items: List<QuizItemResponse>,
    val usedKeyIndex: Int = 0
)

data class AiVocabFilterResponse(
    val matchedIds: List<Long>,
    val summary: String,
    val suggestedTag: String = "",
    val usedKeyIndex: Int = 0
)

sealed class GroqResult<out T> {
    data class Success<T>(val data: T) : GroqResult<T>()
    data class Error(val message: String, val isMissingKey: Boolean = false) : GroqResult<Nothing>()
}

class GroqApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun defineWord(
        apiKey: String,
        modelId: String,
        word: String,
        contextSentence: String,
        includeHindi: Boolean,
        customSystemPrompt: String = ""
    ): GroqResult<WordDefinitionResponse> = defineWordWithFailover(
        apiKeys = listOf(apiKey),
        modelId = modelId,
        word = word,
        contextSentence = contextSentence,
        includeHindi = includeHindi,
        customSystemPrompt = customSystemPrompt
    )

    suspend fun defineWordWithFailover(
        apiKeys: List<String>,
        modelId: String,
        word: String,
        contextSentence: String,
        includeHindi: Boolean,
        customSystemPrompt: String = ""
    ): GroqResult<WordDefinitionResponse> = withContext(Dispatchers.IO) {
        val hindiRule = if (includeHindi) {
            "Provide a concise, everyday, easy-to-understand simple Hindi meaning in Devanagari script for \"simple_hindi_meaning\"."
        } else {
            "Set \"simple_hindi_meaning\" to an empty string \"\"."
        }

        val basePrompt = customSystemPrompt.trim().ifBlank { GroqSettings.DEFAULT_SYSTEM_PROMPT }
        val jsonGuard = if (!basePrompt.lowercase().contains("json")) {
            "\nRespond ONLY with a valid JSON object using keys: \"word\", \"part_of_speech\", \"general_meaning\", \"context_meaning\", \"simple_hindi_meaning\", \"context_note\"."
        } else {
            ""
        }
        val systemPrompt = "$basePrompt$jsonGuard\n$hindiRule"
        val userPrompt = "Word: \"$word\"\nSentence: \"${contextSentence.ifBlank { word }}\""

        executeChatJsonWithFailover(
            apiKeys = apiKeys,
            modelId = modelId,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            temperature = 0.2
        ) { content, keyIndex ->
            parseDefinitionJson(content, word, includeHindi, keyIndex)
        }
    }

    suspend fun fetchAvailableModels(apiKey: String): GroqResult<List<String>> =
        fetchAvailableModelsWithFailover(listOf(apiKey))

    suspend fun fetchAvailableModelsWithFailover(apiKeys: List<String>): GroqResult<List<String>> =
        withContext(Dispatchers.IO) {
            val cleanedKeys = apiKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleanedKeys.isEmpty()) {
                return@withContext GroqResult.Error(
                    message = "Add a Groq API key first to load live models.",
                    isMissingKey = true
                )
            }

            var lastError = "Could not load models from Groq."
            for ((index, key) in cleanedKeys.withIndex()) {
                val request = Request.Builder()
                    .url(MODELS_URL)
                    .addHeader("Authorization", "Bearer $key")
                    .get()
                    .build()
                try {
                    client.newCall(request).execute().use { response ->
                        val bodyString = response.body?.string().orEmpty()
                        if (!response.isSuccessful) {
                            lastError = "Key #${index + 1}: ${mapHttpError(response.code, bodyString)}"
                            return@use
                        }
                        val models = parseModelsResponse(bodyString)
                        return@withContext if (models.isEmpty()) {
                            GroqResult.Error("Connected to Groq, but no compatible chat models were returned.")
                        } else {
                            GroqResult.Success(models)
                        }
                    }
                } catch (e: Exception) {
                    lastError = "Key #${index + 1}: ${mapNetworkError(e)}"
                }
            }
            GroqResult.Error(lastError)
        }

    suspend fun testSingleKey(apiKey: String): GroqResult<Int> = withContext(Dispatchers.IO) {
        when (val result = fetchAvailableModelsWithFailover(listOf(apiKey))) {
            is GroqResult.Success -> GroqResult.Success(result.data.size)
            is GroqResult.Error -> result
        }
    }

    suspend fun testConnection(apiKey: String): GroqResult<Int> = testSingleKey(apiKey)

    // -------------------- Experimental AI Memory Coach --------------------

    suspend fun generateMemoryHook(
        apiKeys: List<String>,
        modelId: String,
        entry: VocabEntity,
        includeHindi: Boolean
    ): GroqResult<MemoryHookResponse> = withContext(Dispatchers.IO) {
        val systemPrompt =
            "You are a vivid vocabulary memory coach. Respond ONLY with a valid JSON object using keys: " +
                "\"mnemonic\" (memorable visual association or word-sound hook), " +
                "\"etymology\" (concise root origin), " +
                "\"synonyms_nuance\" (array of 3 strings like 'word — slight nuance difference'), " +
                "\"misuse_trap\" (one common mistake learners make), " +
                "\"example_sentences\" (array of 3 natural sentences in varied contexts)."
        val hindiLine = if (includeHindi && entry.hindiMeaning.isNotBlank()) "\nHindi: ${entry.hindiMeaning}" else ""
        val userPrompt =
            "Word: ${entry.word} (${entry.partOfSpeech})\n" +
                "General meaning: ${entry.generalMeaning.ifBlank { entry.englishMeaning }}\n" +
                "Context meaning: ${entry.englishMeaning}\n" +
                "Book sentence: ${entry.sourceSentence}$hindiLine"

        executeChatJsonWithFailover(apiKeys, modelId, systemPrompt, userPrompt, 0.5) { json, keyIndex ->
            val obj = extractJsonObject(json) ?: return@executeChatJsonWithFailover null
            MemoryHookResponse(
                mnemonic = obj.optString("mnemonic").trim(),
                etymology = obj.optString("etymology").trim(),
                synonymsNuance = obj.optJSONArray("synonyms_nuance").toStringList(),
                misuseTrap = obj.optString("misuse_trap").trim(),
                exampleSentences = obj.optJSONArray("example_sentences").toStringList(),
                usedKeyIndex = keyIndex
            ).takeIf { it.mnemonic.isNotBlank() || it.exampleSentences.isNotEmpty() }
        }
    }

    suspend fun generateStory(
        apiKeys: List<String>,
        modelId: String,
        words: List<VocabEntity>,
        includeHindi: Boolean
    ): GroqResult<StoryWeaverResponse> = withContext(Dispatchers.IO) {
        val systemPrompt =
            "You are a creative language coach. Write a compelling micro-story under 135 words that naturally weaves in ALL target words. " +
                "Wrap each target word in **double asterisks** inside the story. " +
                "Respond ONLY with a valid JSON object using keys: \"title\", \"story\", \"question\" (1 comprehension question testing word nuance), \"answer\"."
        val wordList = words.joinToString("\n") {
            "- ${it.word}: ${it.englishMeaning}" + (if (includeHindi && it.hindiMeaning.isNotBlank()) " (${it.hindiMeaning})" else "")
        }
        val userPrompt = "Weave these words naturally into one story:\n$wordList"

        executeChatJsonWithFailover(apiKeys, modelId, systemPrompt, userPrompt, 0.7) { json, keyIndex ->
            val obj = extractJsonObject(json) ?: return@executeChatJsonWithFailover null
            StoryWeaverResponse(
                title = obj.optString("title").trim().ifBlank { "Memory Story" },
                story = obj.optString("story").trim(),
                question = obj.optString("question").trim(),
                answer = obj.optString("answer").trim(),
                usedKeyIndex = keyIndex
            ).takeIf { it.story.isNotBlank() }
        }
    }

    suspend fun evaluateSentence(
        apiKeys: List<String>,
        modelId: String,
        word: String,
        generalMeaning: String,
        contextMeaning: String,
        userSentence: String
    ): GroqResult<SentenceEvalResponse> = withContext(Dispatchers.IO) {
        val systemPrompt =
            "You are a strict yet encouraging English tutor grading how well a learner used a vocabulary word. " +
                "Respond ONLY with a valid JSON object using keys: " +
                "\"score\" (integer 1 to 5), \"verdict\" (short label like 'Spot On', 'Almost There', 'Needs Work'), " +
                "\"feedback\" (concise constructive critique), \"nuance_tip\" (tip about tone/collocation/general vs context nuance), " +
                "\"upgraded_sentence\" (a polished natural version of the user's sentence)."
        val userPrompt =
            "Target word: \"$word\"\nGeneral meaning: $generalMeaning\nContext meaning: $contextMeaning\nLearner's sentence: \"$userSentence\""

        executeChatJsonWithFailover(apiKeys, modelId, systemPrompt, userPrompt, 0.25) { json, keyIndex ->
            val obj = extractJsonObject(json) ?: return@executeChatJsonWithFailover null
            SentenceEvalResponse(
                score = obj.optInt("score", 3).coerceIn(1, 5),
                verdict = obj.optString("verdict").trim().ifBlank { "Reviewed" },
                feedback = obj.optString("feedback").trim(),
                nuanceTip = obj.optString("nuance_tip").trim(),
                upgradedSentence = obj.optString("upgraded_sentence").trim(),
                usedKeyIndex = keyIndex
            ).takeIf { it.feedback.isNotBlank() }
        }
    }

    suspend fun generateNuanceQuiz(
        apiKeys: List<String>,
        modelId: String,
        words: List<VocabEntity>
    ): GroqResult<NuanceQuizResponse> = withContext(Dispatchers.IO) {
        val targetWords = words.take(5)
        val systemPrompt =
            "You are a vocabulary quiz designer. Create ${targetWords.size} multiple-choice nuance questions (one per word). " +
                "Each question presents a fresh sentence using the word (or a blank) and asks for the best contextual meaning or usage. " +
                "Respond ONLY with a valid JSON object: {\"items\": [{\"word\": \"...\", \"question\": \"...\", \"options\": [\"A\", \"B\", \"C\", \"D\"], \"correct_index\": 0, \"explanation\": \"...\"}]}."
        val wordList = targetWords.joinToString("\n") {
            "- ${it.word}: general=${it.generalMeaning.ifBlank { it.englishMeaning }}; context=${it.englishMeaning}"
        }
        val userPrompt = "Generate nuance MCQs for:\n$wordList"

        executeChatJsonWithFailover(apiKeys, modelId, systemPrompt, userPrompt, 0.4) { json, keyIndex ->
            val obj = extractJsonObject(json) ?: return@executeChatJsonWithFailover null
            val arr = obj.optJSONArray("items") ?: return@executeChatJsonWithFailover null
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val options = item.optJSONArray("options").toStringList()
                    if (options.size < 2) continue
                    add(
                        QuizItemResponse(
                            word = item.optString("word").trim(),
                            question = item.optString("question").trim(),
                            options = options.take(4),
                            correctIndex = item.optInt("correct_index", 0).coerceIn(0, options.take(4).lastIndex),
                            explanation = item.optString("explanation").trim()
                        )
                    )
                }
            }
            if (items.isEmpty()) null else NuanceQuizResponse(items, usedKeyIndex = keyIndex)
        }
    }

    suspend fun filterVocabWithAi(
        apiKeys: List<String>,
        modelId: String,
        query: String,
        items: List<VocabEntity>
    ): GroqResult<AiVocabFilterResponse> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext GroqResult.Success(AiVocabFilterResponse(emptyList(), "Your vocabulary vault is empty."))
        }
        val compactLimit = if (items.size > 250) 48 else 80
        val catalog = items.take(500).joinToString("\n") { v ->
            val meaning = v.generalMeaning.ifBlank { v.englishMeaning }.replace("\n", " ").take(compactLimit)
            val tagPart = if (v.customTag.isNotBlank()) ",tag=${v.customTag}" else ""
            val pinPart = if (v.isPinned) ",pinned" else ""
            "${v.id}|${v.word}|${v.partOfSpeech}|$meaning|${v.bookTitle.take(24)}|${v.autoStatusLabel},lapses=${v.lapsesCount}$tagPart$pinPart"
        }
        val systemPrompt =
            "You are a smart vocabulary search & study-deck curator. " +
                "Given a user request and a pipe-delimited list of vocabulary entries (id|word|pos|meaning|book|status), " +
                "select ONLY the IDs that genuinely match the request (semantic topic, tone, difficulty, part of speech, book, or learning status). " +
                "If the user asks for a number (e.g. '10 words'), limit matched_ids to at most that number, prioritizing unlearned/struggling words. " +
                "Respond ONLY with a valid JSON object: " +
                "{\"matched_ids\": [1, 2], \"summary\": \"short 1-line explanation\", \"suggested_tag\": \"optional-short-tag\"}."
        val userPrompt = "User request: \"$query\"\n\nVocabulary entries:\n$catalog"

        executeChatJsonWithFailover(apiKeys, modelId, systemPrompt, userPrompt, 0.15) { json, keyIndex ->
            val obj = extractJsonObject(json) ?: return@executeChatJsonWithFailover null
            val validIds = items.map { it.id }.toSet()
            val arr = obj.optJSONArray("matched_ids") ?: JSONArray()
            val matched = buildList {
                for (i in 0 until arr.length()) {
                    val id = arr.optLong(i, -1L)
                    if (id in validIds && !contains(id)) add(id)
                }
            }
            AiVocabFilterResponse(
                matchedIds = matched,
                summary = obj.optString("summary").trim().ifBlank { "Matched ${matched.size} words for \"$query\"" },
                suggestedTag = obj.optString("suggested_tag").trim().take(24),
                usedKeyIndex = keyIndex
            )
        }
    }

    private fun <T> executeChatJsonWithFailover(
        apiKeys: List<String>,
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        parser: (String, Int) -> T?
    ): GroqResult<T> {
        val cleanedKeys = apiKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanedKeys.isEmpty()) {
            return GroqResult.Error(
                message = "No Groq API key saved yet. Add your key(s) from console.groq.com/keys in Settings.",
                isMissingKey = true
            )
        }

        val payload = JSONObject().apply {
            put("model", modelId.trim().ifBlank { GroqSettings.DEFAULT_GROQ_MODEL })
            put("temperature", temperature)
            put("response_format", JSONObject().put("type", "json_object"))
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userPrompt))
            })
        }
        val bodyBytes = payload.toString()

        var lastError = "Failed to contact Groq API."
        for ((index, key) in cleanedKeys.withIndex()) {
            val request = Request.Builder()
                .url(CHAT_COMPLETIONS_URL)
                .addHeader("Authorization", "Bearer $key")
                .addHeader("Content-Type", "application/json")
                .post(bodyBytes.toRequestBody(jsonMediaType))
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        lastError = if (cleanedKeys.size > 1) {
                            "Key #${index + 1}: ${mapHttpError(response.code, bodyString)}"
                        } else {
                            mapHttpError(response.code, bodyString)
                        }
                        // Fail over on auth, rate limit, server, or generic request errors
                        return@use
                    }
                    val content = extractMessageContent(bodyString)
                    val parsed = content?.let { parser(it, index) }
                    return if (parsed != null) {
                        GroqResult.Success(parsed)
                    } else {
                        GroqResult.Error("The model returned an unexpected response format. Try another model or tap retry.")
                    }
                }
            } catch (e: Exception) {
                lastError = if (cleanedKeys.size > 1) {
                    "Key #${index + 1}: ${mapNetworkError(e)}"
                } else {
                    mapNetworkError(e)
                }
            }
        }
        return GroqResult.Error(
            if (cleanedKeys.size > 1) "All ${cleanedKeys.size} API keys failed. Last error: $lastError" else lastError
        )
    }

    private fun extractMessageContent(responseBody: String): String? {
        return runCatching {
            val root = JSONObject(responseBody)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            choices.getJSONObject(0)
                .getJSONObject("message")
                .optString("content")
                .trim()
        }.getOrNull()
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        return runCatching {
            val cleaned = raw
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            val slice = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
            JSONObject(slice)
        }.getOrNull()
    }

    private fun parseDefinitionJson(
        contentRaw: String,
        fallbackWord: String,
        includeHindi: Boolean,
        usedKeyIndex: Int
    ): WordDefinitionResponse? {
        val obj = extractJsonObject(contentRaw) ?: return null
        val contextMeaning = obj.optString("context_meaning").trim()
            .ifBlank { obj.optString("english_meaning").trim() }
        val generalMeaning = obj.optString("general_meaning").trim()
            .ifBlank { contextMeaning }
        if (contextMeaning.isBlank() && generalMeaning.isBlank()) return null

        return WordDefinitionResponse(
            word = obj.optString("word").trim().ifBlank { fallbackWord },
            partOfSpeech = obj.optString("part_of_speech").trim().ifBlank { "term" },
            generalMeaning = generalMeaning,
            contextMeaning = contextMeaning.ifBlank { generalMeaning },
            simpleHindiMeaning = if (includeHindi) obj.optString("simple_hindi_meaning").trim() else "",
            contextNote = obj.optString("context_note").trim(),
            usedKeyIndex = usedKeyIndex
        )
    }

    private fun parseModelsResponse(bodyString: String): List<String> {
        val root = JSONObject(bodyString)
        val data = root.optJSONArray("data") ?: JSONArray()
        val excludedTokens = listOf(
            "whisper", "guard", "audio", "tts", "playai",
            "orpheus", "moderation", "safeguard", "embed"
        )
        return buildList {
            for (i in 0 until data.length()) {
                val id = data.optJSONObject(i)?.optString("id").orEmpty().trim()
                val lower = id.lowercase()
                if (id.isNotBlank() && excludedTokens.none { lower.contains(it) }) {
                    add(id)
                }
            }
        }.distinct().sorted()
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                val s = optString(i).trim()
                if (s.isNotBlank()) add(s)
            }
        }
    }

    private fun mapHttpError(code: Int, body: String): String {
        val apiError = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")

        return when (code) {
            401 -> "Invalid or revoked Groq API key (401). Double-check your gsk_ key in Settings."
            403 -> "Access denied by Groq API (403). Verify your API key permissions."
            429 -> "Rate limit reached (429)."
            404 -> if (apiError.isNotBlank()) "Model unavailable: $apiError" else "Selected model was not found (404). Try refreshing models in Settings."
            in 500..599 -> "Groq service is temporarily unavailable ($code)."
            else -> if (apiError.isNotBlank()) "Groq API error ($code): $apiError" else "Request failed with HTTP $code."
        }
    }

    private fun mapNetworkError(error: Exception): String {
        return when (error) {
            is UnknownHostException, is ConnectException ->
                "You appear to be offline. Cached definitions still work."
            is SocketTimeoutException ->
                "Connection to Groq timed out."
            is IOException ->
                "Network error: ${error.localizedMessage ?: "unable to connect"}"
            else ->
                "Unexpected error: ${error.localizedMessage ?: "please try again"}"
        }
    }

    companion object {
        const val CHAT_COMPLETIONS_URL = "https://api.groq.com/openai/v1/chat/completions"
        const val MODELS_URL = "https://api.groq.com/openai/v1/models"
    }
}
