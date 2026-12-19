package com.example.ui.reader

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.BookEntity
import com.example.data.local.GroqSettings
import com.example.data.local.PreferencesManager
import com.example.data.local.ReaderSettings
import com.example.data.local.ReaderThemeMode
import com.example.data.local.VocabEntity
import com.example.data.remote.GroqApiClient
import com.example.data.remote.GroqResult
import com.example.data.repository.BookRepository
import com.example.data.repository.VocabRepository
import com.example.reader.FontManager
import com.example.reader.ParsedBook
import com.example.reader.TappedWordContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PdfViewMode {
    REFLOW,
    ORIGINAL
}

data class ScrollRequest(
    val chapterIndex: Int,
    val blockIndex: Int,
    val scrollOffset: Int = 0,
    val requestId: Long = System.nanoTime()
)

sealed interface LookupSheetState {
    data object Hidden : LookupSheetState
    data class Loading(
        val word: String,
        val sentence: String
    ) : LookupSheetState

    data class Ready(
        val entry: VocabEntity,
        val fromCache: Boolean,
        val justSaved: Boolean,
        val isRedefining: Boolean = false
    ) : LookupSheetState

    data class Error(
        val word: String,
        val sentence: String,
        val message: String,
        val isMissingKey: Boolean
    ) : LookupSheetState
}

data class ReaderUiState(
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val book: BookEntity? = null,
    val parsedBook: ParsedBook? = null,
    val currentChapterIndex: Int = 0,
    val initialScrollIndex: Int = 0,
    val initialScrollOffset: Int = 0,
    val scrollRequest: ScrollRequest? = null,
    val progressPercent: Int = 0,
    val pdfViewMode: PdfViewMode = PdfViewMode.REFLOW,
    val chromeVisible: Boolean = true,
    val showAppearanceSheet: Boolean = false,
    val showContentsSheet: Boolean = false,
    val contentsInitialTab: ContentsTab = ContentsTab.CHAPTERS,
    val lookupState: LookupSheetState = LookupSheetState.Hidden,
    val fontMessage: String? = null
)

class ReaderViewModel(
    private val bookId: Long,
    private val bookRepository: BookRepository,
    private val vocabRepository: VocabRepository,
    private val preferences: PreferencesManager,
    private val groqClient: GroqApiClient,
    val fontManager: FontManager
) : ViewModel() {

    val readerSettings: StateFlow<ReaderSettings> = preferences.readerSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReaderSettings()
    )

    val groqSettings: StateFlow<GroqSettings> = preferences.groqSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GroqSettings()
    )

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var lookupJob: Job? = null

    init {
        loadBook()
    }

    private fun loadBook() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            val entity = bookRepository.getBookById(bookId)
            if (entity == null) {
                _uiState.update { it.copy(isLoading = false, loadError = "Book not found in local library.") }
                return@launch
            }
            bookRepository.touchLastOpened(bookId)
            val parsedResult = bookRepository.loadParsedBook(entity)
            parsedResult.onSuccess { parsed ->
                val maxIdx = (parsed.chapters.size - 1).coerceAtLeast(0)
                val restoredChapter = entity.lastChapterIndex.coerceIn(0, maxIdx)
                val chapterBlocks = parsed.chapters.getOrNull(restoredChapter)?.blocks?.size ?: 1
                val safeBlock = entity.lastPageIndex.coerceIn(0, (chapterBlocks - 1).coerceAtLeast(0))
                val updatedProgress = calculateProgress(restoredChapter, parsed.chapters.size, safeBlock, chapterBlocks)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        book = entity.copy(chapterCount = parsed.chapters.size),
                        parsedBook = parsed,
                        currentChapterIndex = restoredChapter,
                        initialScrollIndex = safeBlock,
                        initialScrollOffset = entity.lastScrollOffset.coerceAtLeast(0),
                        scrollRequest = ScrollRequest(
                            chapterIndex = restoredChapter,
                            blockIndex = safeBlock,
                            scrollOffset = entity.lastScrollOffset.coerceAtLeast(0)
                        ),
                        progressPercent = updatedProgress
                    )
                }
                // Sync updated chapter count if EPUB parser discovered more chapters
                if (parsed.chapters.size != entity.chapterCount) {
                    persistPosition(restoredChapter, safeBlock, entity.lastScrollOffset.coerceAtLeast(0), updatedProgress)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        book = entity,
                        loadError = err.localizedMessage ?: "Unable to open this file."
                    )
                }
            }
        }
    }

    fun toggleChrome() {
        _uiState.update { it.copy(chromeVisible = !it.chromeVisible) }
    }

    fun togglePdfMode() {
        _uiState.update {
            val next = if (it.pdfViewMode == PdfViewMode.REFLOW) PdfViewMode.ORIGINAL else PdfViewMode.REFLOW
            it.copy(pdfViewMode = next)
        }
    }

    fun openContentsSheet(tab: ContentsTab = ContentsTab.CHAPTERS) {
        _uiState.update { it.copy(showContentsSheet = true, contentsInitialTab = tab) }
    }

    fun closeContentsSheet() {
        _uiState.update { it.copy(showContentsSheet = false) }
    }

    fun goToChapter(index: Int, blockIndex: Int = 0) {
        val parsed = _uiState.value.parsedBook ?: return
        val maxIdx = (parsed.chapters.size - 1).coerceAtLeast(0)
        val safeChapter = index.coerceIn(0, maxIdx)
        val totalBlocks = parsed.chapters.getOrNull(safeChapter)?.blocks?.size ?: 1
        val safeBlock = blockIndex.coerceIn(0, (totalBlocks - 1).coerceAtLeast(0))
        val progress = calculateProgress(safeChapter, parsed.chapters.size, safeBlock, totalBlocks)
        _uiState.update {
            it.copy(
                currentChapterIndex = safeChapter,
                initialScrollIndex = safeBlock,
                initialScrollOffset = 0,
                scrollRequest = ScrollRequest(chapterIndex = safeChapter, blockIndex = safeBlock, scrollOffset = 0),
                progressPercent = progress
            )
        }
        persistPosition(safeChapter, safeBlock, 0, progress)
    }

    fun consumeScrollRequest(requestId: Long) {
        _uiState.update { state ->
            if (state.scrollRequest?.requestId == requestId) {
                state.copy(scrollRequest = null)
            } else state
        }
    }

    fun updateScrollPosition(firstVisibleItemIndex: Int, scrollOffset: Int, totalItemsInChapter: Int) {
        val parsed = _uiState.value.parsedBook ?: return
        val chapterIdx = _uiState.value.currentChapterIndex
        val safeItem = firstVisibleItemIndex.coerceIn(0, (totalItemsInChapter - 1).coerceAtLeast(0))
        val progress = calculateProgress(chapterIdx, parsed.chapters.size, safeItem, totalItemsInChapter)
        if (progress != _uiState.value.progressPercent) {
            _uiState.update { it.copy(progressPercent = progress) }
        }
        persistPosition(chapterIdx, safeItem, scrollOffset, progress)
    }

    private fun calculateProgress(
        chapterIndex: Int,
        chapterCount: Int,
        itemIndex: Int,
        totalItems: Int
    ): Int {
        if (chapterCount <= 0) return 0
        val withinChapter = if (totalItems <= 1) 1f else (itemIndex.toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
        val overall = (chapterIndex.toFloat() + withinChapter) / chapterCount.toFloat()
        return (overall * 100f).toInt().coerceIn(0, 100)
    }

    private fun persistPosition(chapterIdx: Int, itemIdx: Int, scrollOffset: Int, progress: Int) {
        val count = _uiState.value.parsedBook?.chapters?.size ?: 1
        viewModelScope.launch {
            bookRepository.saveReadingPosition(
                bookId = bookId,
                chapterIndex = chapterIdx,
                pageIndex = itemIdx,
                scrollOffset = scrollOffset,
                progressPercent = progress,
                chapterCount = count
            )
        }
    }

    fun onWordHeldForLookup(context: TappedWordContext) {
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch {
            val cached = vocabRepository.findLocalDefinition(context.normalizedWord)
            if (cached != null) {
                _uiState.update {
                    it.copy(
                        lookupState = LookupSheetState.Ready(
                            entry = cached,
                            fromCache = true,
                            justSaved = false
                        )
                    )
                }
                return@launch
            }
            fetchFromGroqAndSave(context.cleanedWord, context.sourceSentence, replaceExistingId = null)
        }
    }

    fun redefineWithGroq(word: String, sentence: String, existingId: Long?) {
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch {
            val current = _uiState.value.lookupState
            if (current is LookupSheetState.Ready) {
                _uiState.update { it.copy(lookupState = current.copy(isRedefining = true)) }
            }
            fetchFromGroqAndSave(word, sentence, replaceExistingId = existingId)
        }
    }

    private suspend fun fetchFromGroqAndSave(
        word: String,
        sentence: String,
        replaceExistingId: Long?
    ) {
        _uiState.update {
            if (it.lookupState is LookupSheetState.Ready && replaceExistingId != null) {
                it
            } else {
                it.copy(lookupState = LookupSheetState.Loading(word, sentence))
            }
        }
        val settings = preferences.groqSettings.first()
        val bookTitle = _uiState.value.book?.title ?: "Reading"

        when (
            val result = groqClient.defineWord(
                apiKey = settings.apiKey,
                modelId = settings.activeModelId,
                word = word,
                contextSentence = sentence,
                includeHindi = settings.includeHindiMeaning
            )
        ) {
            is GroqResult.Success -> {
                val def = result.data
                val entity = VocabEntity(
                    id = replaceExistingId ?: 0L,
                    word = def.word.ifBlank { word },
                    normalizedWord = def.word.ifBlank { word }.lowercase().trim(),
                    partOfSpeech = def.partOfSpeech,
                    englishMeaning = def.englishMeaning,
                    hindiMeaning = def.simpleHindiMeaning,
                    contextNote = def.contextNote,
                    sourceSentence = sentence,
                    bookTitle = bookTitle,
                    createdAt = System.currentTimeMillis(),
                    masteryLevel = 0
                )
                val savedId = vocabRepository.saveVocab(entity)
                _uiState.update {
                    it.copy(
                        lookupState = LookupSheetState.Ready(
                            entry = entity.copy(id = savedId),
                            fromCache = false,
                            justSaved = true,
                            isRedefining = false
                        )
                    )
                }
            }
            is GroqResult.Error -> {
                _uiState.update {
                    it.copy(
                        lookupState = LookupSheetState.Error(
                            word = word,
                            sentence = sentence,
                            message = result.message,
                            isMissingKey = result.isMissingKey
                        )
                    )
                }
            }
        }
    }

    fun undoSavedWord(id: Long) {
        viewModelScope.launch {
            vocabRepository.deleteById(id)
            _uiState.update { it.copy(lookupState = LookupSheetState.Hidden) }
        }
    }

    fun dismissLookupSheet() {
        lookupJob?.cancel()
        _uiState.update { it.copy(lookupState = LookupSheetState.Hidden) }
    }

    fun setAppearanceSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showAppearanceSheet = visible) }
    }

    fun setReaderTheme(theme: ReaderThemeMode) {
        viewModelScope.launch { preferences.setReaderTheme(theme) }
    }

    fun setFontSize(sizeSp: Float) {
        viewModelScope.launch { preferences.setFontSize(sizeSp) }
    }

    fun setLineHeight(multiplier: Float) {
        viewModelScope.launch { preferences.setLineHeight(multiplier) }
    }

    fun setHorizontalMargin(marginDp: Float) {
        viewModelScope.launch { preferences.setHorizontalMargin(marginDp) }
    }

    fun setSelectedFont(fontKey: String) {
        viewModelScope.launch { preferences.setSelectedFontKey(fontKey) }
    }

    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val res = fontManager.importFont(uri)
            res.onSuccess { record ->
                preferences.addCustomFont(record)
                _uiState.update { it.copy(fontMessage = "Loaded font \"${record.displayName}\"") }
            }.onFailure { err ->
                _uiState.update { it.copy(fontMessage = err.localizedMessage ?: "Failed to load font file.") }
            }
        }
    }

    fun deleteCustomFont(fileName: String) {
        viewModelScope.launch {
            fontManager.deleteFontFile(fileName)
            preferences.removeCustomFont(fileName)
        }
    }

    fun clearFontMessage() {
        _uiState.update { it.copy(fontMessage = null) }
    }

    class Factory(
        private val bookId: Long,
        private val bookRepository: BookRepository,
        private val vocabRepository: VocabRepository,
        private val preferences: PreferencesManager,
        private val groqClient: GroqApiClient,
        private val fontManager: FontManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReaderViewModel(
                bookId = bookId,
                bookRepository = bookRepository,
                vocabRepository = vocabRepository,
                preferences = preferences,
                groqClient = groqClient,
                fontManager = fontManager
            ) as T
        }
    }
}
