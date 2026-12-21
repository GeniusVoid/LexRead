package com.example.ui.vocab

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesManager
import com.example.data.local.VocabEntity
import com.example.data.remote.GroqApiClient
import com.example.data.remote.GroqResult
import com.example.data.remote.MemoryHookResponse
import com.example.data.remote.NuanceQuizResponse
import com.example.data.remote.SentenceEvalResponse
import com.example.data.remote.StoryWeaverResponse
import com.example.data.repository.VocabRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CoachTab(val label: String) {
    HOOK("Memory Hook"),
    STORY("Story Weaver"),
    SENTENCE("Sentence Lab"),
    QUIZ("Nuance Quiz")
}

data class AiCoachUiState(
    val activeTab: CoachTab = CoachTab.HOOK,
    val words: List<VocabEntity> = emptyList(),
    val selectedWordIndex: Int = 0,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hookResult: MemoryHookResponse? = null,
    val storyResult: StoryWeaverResponse? = null,
    val storyAnswerRevealed: Boolean = false,
    val sentenceDraft: String = "",
    val sentenceEval: SentenceEvalResponse? = null,
    val quizResult: NuanceQuizResponse? = null,
    val quizCurrentIndex: Int = 0,
    val quizSelectedOption: Int? = null,
    val quizScore: Int = 0
) {
    val selectedWord: VocabEntity?
        get() = words.getOrNull(selectedWordIndex.coerceIn(0, (words.size - 1).coerceAtLeast(0)))
}

class AiCoachViewModel(
    private val groqClient: GroqApiClient,
    private val preferences: PreferencesManager,
    private val vocabRepository: VocabRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiCoachUiState())
    val uiState: StateFlow<AiCoachUiState> = _uiState.asStateFlow()

    fun setWords(items: List<VocabEntity>) {
        val sorted = items.sortedBy { it.masteryLevel }
        _uiState.update { state ->
            state.copy(
                words = sorted,
                selectedWordIndex = state.selectedWordIndex.coerceIn(0, (sorted.size - 1).coerceAtLeast(0))
            )
        }
    }

    fun selectTab(tab: CoachTab) {
        _uiState.update { it.copy(activeTab = tab, errorMessage = null) }
    }

    fun nextWord() {
        val size = _uiState.value.words.size
        if (size == 0) return
        _uiState.update {
            it.copy(
                selectedWordIndex = (it.selectedWordIndex + 1) % size,
                hookResult = null,
                sentenceEval = null,
                sentenceDraft = "",
                errorMessage = null
            )
        }
    }

    fun prevWord() {
        val size = _uiState.value.words.size
        if (size == 0) return
        _uiState.update {
            it.copy(
                selectedWordIndex = if (it.selectedWordIndex - 1 < 0) size - 1 else it.selectedWordIndex - 1,
                hookResult = null,
                sentenceEval = null,
                sentenceDraft = "",
                errorMessage = null
            )
        }
    }

    fun generateMemoryHook() {
        val entry = _uiState.value.selectedWord ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, hookResult = null) }
            val settings = preferences.groqSettings.first()
            when (
                val res = groqClient.generateMemoryHook(
                    apiKeys = settings.activeKeys,
                    modelId = settings.activeModelId,
                    entry = entry,
                    includeHindi = settings.includeHindiMeaning
                )
            ) {
                is GroqResult.Success -> _uiState.update { it.copy(isLoading = false, hookResult = res.data) }
                is GroqResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun generateStory() {
        val list = _uiState.value.words.shuffled().take(5)
        if (list.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, storyResult = null, storyAnswerRevealed = false) }
            val settings = preferences.groqSettings.first()
            when (
                val res = groqClient.generateStory(
                    apiKeys = settings.activeKeys,
                    modelId = settings.activeModelId,
                    words = list,
                    includeHindi = settings.includeHindiMeaning
                )
            ) {
                is GroqResult.Success -> _uiState.update { it.copy(isLoading = false, storyResult = res.data) }
                is GroqResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun revealStoryAnswer() {
        _uiState.update { it.copy(storyAnswerRevealed = true) }
    }

    fun updateSentenceDraft(text: String) {
        _uiState.update { it.copy(sentenceDraft = text) }
    }

    fun evaluateSentence() {
        val entry = _uiState.value.selectedWord ?: return
        val draft = _uiState.value.sentenceDraft.trim()
        if (draft.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, sentenceEval = null) }
            val settings = preferences.groqSettings.first()
            when (
                val res = groqClient.evaluateSentence(
                    apiKeys = settings.activeKeys,
                    modelId = settings.activeModelId,
                    word = entry.word,
                    generalMeaning = entry.generalMeaning.ifBlank { entry.englishMeaning },
                    contextMeaning = entry.englishMeaning,
                    userSentence = draft
                )
            ) {
                is GroqResult.Success -> {
                    if (res.data.score >= 4) {
                        vocabRepository.setMastery(entry.id, 1)
                    }
                    _uiState.update { it.copy(isLoading = false, sentenceEval = res.data) }
                }
                is GroqResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun generateNuanceQuiz() {
        val list = _uiState.value.words.shuffled().take(5)
        if (list.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    quizResult = null,
                    quizCurrentIndex = 0,
                    quizSelectedOption = null,
                    quizScore = 0
                )
            }
            val settings = preferences.groqSettings.first()
            when (
                val res = groqClient.generateNuanceQuiz(
                    apiKeys = settings.activeKeys,
                    modelId = settings.activeModelId,
                    words = list
                )
            ) {
                is GroqResult.Success -> _uiState.update { it.copy(isLoading = false, quizResult = res.data) }
                is GroqResult.Error -> _uiState.update { it.copy(isLoading = false, errorMessage = res.message) }
            }
        }
    }

    fun selectQuizOption(index: Int) {
        val state = _uiState.value
        val quiz = state.quizResult ?: return
        val item = quiz.items.getOrNull(state.quizCurrentIndex) ?: return
        if (state.quizSelectedOption != null) return
        val correct = index == item.correctIndex
        if (correct) {
            state.words.firstOrNull { it.word.equals(item.word, ignoreCase = true) }?.let { matched ->
                viewModelScope.launch { vocabRepository.setMastery(matched.id, 1) }
            }
        }
        _uiState.update {
            it.copy(
                quizSelectedOption = index,
                quizScore = if (correct) it.quizScore + 1 else it.quizScore
            )
        }
    }

    fun nextQuizQuestion() {
        _uiState.update {
            it.copy(
                quizCurrentIndex = it.quizCurrentIndex + 1,
                quizSelectedOption = null
            )
        }
    }

    class Factory(
        private val groqClient: GroqApiClient,
        private val preferences: PreferencesManager,
        private val vocabRepository: VocabRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AiCoachViewModel(groqClient, preferences, vocabRepository) as T
        }
    }
}
