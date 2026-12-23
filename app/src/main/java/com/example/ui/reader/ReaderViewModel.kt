package com.example.ui.reader

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupFolderManager
import com.example.data.local.BookEntity
import com.example.data.local.GroqSettings
import com.example.data.local.LineNoteEntity
import com.example.data.local.PreferencesManager
import com.example.data.local.ReaderSettings
import com.example.data.local.ReaderThemeMode
import com.example.data.local.VocabEntity
import com.example.data.remote.GroqApiClient
import com.example.data.remote.GroqResult
import com.example.data.repository.BookRepository
import com.example.data.repository.NoteRepository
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
import kotlinx.coroutines.flow.map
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

data class LineNoteTarget(
    val chapterIndex: Int,
    val blockIndex: Int,
    val lineSnippet: String,
    val existingNote: LineNoteEntity? = null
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
        val isRedefining: Boolean = false,
        val usedBackupKeyNumber: Int? = null,
        val chapterIndex: Int = 0,
        val blockIndex: Int = 0
    ) : LookupSheetState

    data class Error(
        val word: String,
        val sentence: String,
        val message: String,
        val isMissingKey: Boolean,
        val chapterIndex: Int = 0,
        val blockIndex: Int = 0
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
    val showBookNotesSheet: Boolean = false,
    val noteModeEnabled: Boolean = false,
    val editingNoteTarget: LineNoteTarget? = null,
    val contentsInitialTab: ContentsTab = ContentsTab.CHAPTERS,
    val lookupState: LookupSheetState = LookupSheetState.Hidden,
    val fontMessage: String? = null
)

class ReaderViewModel(
    private val bookId: Long,
    private val bookRepository: BookRepository,
    private val vocabRepository: VocabRepository,
    private val noteRepository: NoteRepository,
    private val backupManager: BackupFolderManager,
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

    val savedWordsSet: StateFlow<Set<String>> = vocabRepository.allVocab
        .map { list -> list.mapNotNull { it.normalizedWord.lowercase().trim().takeIf(String::isNotBlank) }.toSet() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptySet()
        )

    val notesForBook: StateFlow<List<LineNoteEntity>> = noteRepository.observeNotesForBook(bookId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val notesByBlockKey: StateFlow<Map<Pair<Int, Int>, LineNoteEntity>> = notesForBook
        .map { list -> list.associateBy { it.chapterIndex to it.blockIndex } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    // Check RAM cache synchronously so reopening shows exact chapter/position on frame 0 without a flash
    private val preCached = bookRepository.getCachedBookSync(bookId)
    private val preMeta = bookRepository.getCachedMetaSync(bookId)
    private val preChapter = if (preCached != null && preMeta != null) {
        preMeta.lastChapterIndex.coerceIn(0, (preCached.chapters.size - 1).coerceAtLeast(0))
    } else 0
    private val preBlock = if (preCached != null && preMeta != null) {
        val blocks = preCached.chapters.getOrNull(preChapter)?.blocks?.size ?: 1
        preMeta.lastPageIndex.coerceIn(0, (blocks - 1).coerceAtLeast(0))
    } else 0
    private val preOffset = preMeta?.lastScrollOffset?.coerceAtLeast(0) ?: 0

    private val _uiState = MutableStateFlow(
        ReaderUiState(
            isLoading = preCached == null,
            book = preMeta,
            parsedBook = preCached,
            currentChapterIndex = preChapter,
            initialScrollIndex = preBlock,
            initialScrollOffset = preOffset,
            progressPercent = preMeta?.progressPercent ?: 0,
            scrollRequest = if (preCached != null && preMeta != null) {
                ScrollRequest(preChapter, preBlock, preOffset)
            } else null
        )
    )
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var lookupJob: Job? = null
    private var lastKnownBlockIndex: Int = preBlock
    private var lastKnownScrollOffset: Int = preOffset

    init {
        loadBook()
    }

    private fun loadBook() {
        viewModelScope.launch {
            if (_uiState.value.parsedBook == null) {
                _uiState.update { it.copy(isLoading = true, loadError = null) }
            }
            val entity = bookRepository.getBookById(bookId)
            if (entity == null) {
                _uiState.update { it.copy(isLoading = false, loadError = "Book not found in local library.") }
                return@launch
            }
            bookRepository.touchLastOpened(bookId)
            val savedPdfOriginal = if (entity.format.equals("PDF", ignoreCase = true)) {
                preferences.getBookPdfOriginalMode(bookId)
            } else false
            val savedPdfMode = if (savedPdfOriginal) PdfViewMode.ORIGINAL else PdfViewMode.REFLOW

            val parsedResult = bookRepository.loadParsedBook(entity)
            parsedResult.onSuccess { parsed ->
                val maxIdx = (parsed.chapters.size - 1).coerceAtLeast(0)
                val restoredChapter = entity.lastChapterIndex.coerceIn(0, maxIdx)
                val chapterBlocks = parsed.chapters.getOrNull(restoredChapter)?.blocks?.size ?: 1
                val safeBlock = entity.lastPageIndex.coerceIn(0, (chapterBlocks - 1).coerceAtLeast(0))
                val safeOffset = entity.lastScrollOffset.coerceAtLeast(0)
                val updatedProgress = calculateProgress(restoredChapter, parsed.chapters.size, safeBlock, chapterBlocks)

                lastKnownBlockIndex = safeBlock
                lastKnownScrollOffset = safeOffset

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        book = entity.copy(chapterCount = parsed.chapters.size),
                        parsedBook = parsed,
                        currentChapterIndex = restoredChapter,
                        initialScrollIndex = safeBlock,
                        initialScrollOffset = safeOffset,
                        pdfViewMode = savedPdfMode,
                        scrollRequest = ScrollRequest(
                            chapterIndex = restoredChapter,
                            blockIndex = safeBlock,
                            scrollOffset = safeOffset
                        ),
                        progressPercent = updatedProgress
                    )
                }
                if (parsed.chapters.size != entity.chapterCount) {
                    persistPosition(restoredChapter, safeBlock, safeOffset, updatedProgress)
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

    fun toggleNoteMode() {
        val next = !_uiState.value.noteModeEnabled
        _uiState.update {
            it.copy(
                noteModeEnabled = next,
                fontMessage = if (next) "Note mode ON — tap any paragraph to add or edit a note" else "Note mode OFF"
            )
        }
    }

    fun openLineNoteEditor(chapterIndex: Int, blockIndex: Int, lineSnippet: String) {
        val existing = notesByBlockKey.value[chapterIndex to blockIndex]
        _uiState.update {
            it.copy(
                editingNoteTarget = LineNoteTarget(
                    chapterIndex = chapterIndex,
                    blockIndex = blockIndex,
                    lineSnippet = lineSnippet.take(240),
                    existingNote = existing
                )
            )
        }
    }

    fun dismissLineNoteEditor() {
        _uiState.update { it.copy(editingNoteTarget = null) }
    }

    fun saveLineNote(noteText: String) {
        val target = _uiState.value.editingNoteTarget ?: return
        val cleaned = noteText.trim()
        if (cleaned.isEmpty()) {
            target.existingNote?.let { deleteLineNote(it.id) }
            _uiState.update { it.copy(editingNoteTarget = null) }
            return
        }
        val bookTitle = _uiState.value.book?.title ?: "Book"
        val now = System.currentTimeMillis()
        val entity = LineNoteEntity(
            id = target.existingNote?.id ?: 0L,
            bookId = bookId,
            bookTitle = bookTitle,
            chapterIndex = target.chapterIndex,
            blockIndex = target.blockIndex,
            lineSnippet = target.lineSnippet,
            noteText = cleaned,
            createdAt = target.existingNote?.createdAt ?: now,
            updatedAt = now
        )
        viewModelScope.launch {
            noteRepository.saveNote(entity)
            backupManager.scheduleAutoBackup()
            _uiState.update { it.copy(editingNoteTarget = null, fontMessage = "Note saved") }
        }
    }

    fun deleteLineNote(id: Long) {
        viewModelScope.launch {
            noteRepository.deleteById(id)
            backupManager.scheduleAutoBackup()
            _uiState.update { it.copy(editingNoteTarget = null, fontMessage = "Note deleted") }
        }
    }

    fun openBookNotesSheet() {
        _uiState.update { it.copy(showBookNotesSheet = true) }
    }

    fun closeBookNotesSheet() {
        _uiState.update { it.copy(showBookNotesSheet = false) }
    }

    fun togglePdfMode() {
        val next = if (_uiState.value.pdfViewMode == PdfViewMode.REFLOW) {
            PdfViewMode.ORIGINAL
        } else {
            PdfViewMode.REFLOW
        }
        _uiState.update { it.copy(pdfViewMode = next) }
        viewModelScope.launch {
            preferences.setBookPdfOriginalMode(bookId, next == PdfViewMode.ORIGINAL)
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

        lastKnownBlockIndex = safeBlock
        lastKnownScrollOffset = 0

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
        val safeOffset = scrollOffset.coerceAtLeast(0)
        lastKnownBlockIndex = safeItem
        lastKnownScrollOffset = safeOffset
        val progress = calculateProgress(chapterIdx, parsed.chapters.size, safeItem, totalItemsInChapter)
        if (progress != _uiState.value.progressPercent) {
            _uiState.update { it.copy(progressPercent = progress) }
        }
        persistPosition(chapterIdx, safeItem, safeOffset, progress)
    }

    fun flushPositionNow() {
        val parsed = _uiState.value.parsedBook ?: return
        val chapterIdx = _uiState.value.currentChapterIndex
        val totalItems = parsed.chapters.getOrNull(chapterIdx)?.blocks?.size ?: 1
        val progress = calculateProgress(chapterIdx, parsed.chapters.size, lastKnownBlockIndex, totalItems)
        persistPosition(chapterIdx, lastKnownBlockIndex, lastKnownScrollOffset, progress)
        backupManager.scheduleAutoBackup(debounceMs = 2500L)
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

    fun onWordHeldForLookup(context: TappedWordContext, blockIndex: Int = lastKnownBlockIndex) {
        lookupJob?.cancel()
        val chapterIndex = _uiState.value.currentChapterIndex
        lookupJob = viewModelScope.launch {
            val cached = vocabRepository.findLocalDefinition(context.normalizedWord)
            if (cached != null) {
                _uiState.update {
                    it.copy(
                        lookupState = LookupSheetState.Ready(
                            entry = cached,
                            fromCache = true,
                            justSaved = false,
                            chapterIndex = chapterIndex,
                            blockIndex = blockIndex
                        )
                    )
                }
                return@launch
            }
            fetchFromGroqAndSave(
                word = context.cleanedWord,
                sentence = context.sourceSentence,
                replaceExistingId = null,
                chapterIndex = chapterIndex,
                blockIndex = blockIndex
            )
        }
    }

    fun redefineWithGroq(word: String, sentence: String, existingId: Long?, chapterIndex: Int = _uiState.value.currentChapterIndex, blockIndex: Int = lastKnownBlockIndex) {
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch {
            val current = _uiState.value.lookupState
            if (current is LookupSheetState.Ready) {
                _uiState.update { it.copy(lookupState = current.copy(isRedefining = true)) }
            }
            fetchFromGroqAndSave(word, sentence, replaceExistingId = existingId, chapterIndex = chapterIndex, blockIndex = blockIndex)
        }
    }

    private suspend fun fetchFromGroqAndSave(
        word: String,
        sentence: String,
        replaceExistingId: Long?,
        chapterIndex: Int,
        blockIndex: Int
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
            val result = groqClient.defineWordWithFailover(
                apiKeys = settings.activeKeys,
                modelId = settings.activeModelId,
                word = word,
                contextSentence = sentence,
                includeHindi = settings.includeHindiMeaning,
                customSystemPrompt = settings.customSystemPrompt
            )
        ) {
            is GroqResult.Success -> {
                val def = result.data
                val existing = replaceExistingId?.let { vocabRepository.getById(it) }
                val entity = VocabEntity(
                    id = replaceExistingId ?: 0L,
                    word = def.word.ifBlank { word },
                    normalizedWord = def.word.ifBlank { word }.lowercase().trim(),
                    partOfSpeech = def.partOfSpeech,
                    englishMeaning = def.contextMeaning,
                    generalMeaning = def.generalMeaning,
                    hindiMeaning = def.simpleHindiMeaning,
                    contextNote = def.contextNote,
                    sourceSentence = sentence,
                    bookTitle = bookTitle,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                    masteryLevel = existing?.masteryLevel ?: 0,
                    reviewCount = existing?.reviewCount ?: 0,
                    lapsesCount = existing?.lapsesCount ?: 0,
                    lastReviewedAt = existing?.lastReviewedAt ?: 0L,
                    nextReviewAt = existing?.nextReviewAt ?: 0L,
                    isPinned = existing?.isPinned ?: false,
                    customTag = existing?.customTag ?: ""
                )
                val savedId = vocabRepository.saveVocab(entity)
                backupManager.scheduleAutoBackup()
                _uiState.update {
                    it.copy(
                        lookupState = LookupSheetState.Ready(
                            entry = entity.copy(id = savedId),
                            fromCache = false,
                            justSaved = existing == null,
                            isRedefining = false,
                            usedBackupKeyNumber = if (def.usedKeyIndex > 0) def.usedKeyIndex + 1 else null,
                            chapterIndex = chapterIndex,
                            blockIndex = blockIndex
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
                            isMissingKey = result.isMissingKey,
                            chapterIndex = chapterIndex,
                            blockIndex = blockIndex
                        )
                    )
                }
            }
        }
    }

    fun undoSavedWord(id: Long) {
        viewModelScope.launch {
            vocabRepository.deleteById(id)
            backupManager.scheduleAutoBackup()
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
        viewModelScope.launch {
            preferences.setReaderTheme(theme)
            backupManager.scheduleAutoBackup()
        }
    }

    fun setFontSize(sizeSp: Float) {
        viewModelScope.launch {
            preferences.setFontSize(sizeSp)
            backupManager.scheduleAutoBackup(debounceMs = 2500L)
        }
    }

    fun setLineHeight(multiplier: Float) {
        viewModelScope.launch {
            preferences.setLineHeight(multiplier)
            backupManager.scheduleAutoBackup(debounceMs = 2500L)
        }
    }

    fun setHorizontalMargin(marginDp: Float) {
        viewModelScope.launch {
            preferences.setHorizontalMargin(marginDp)
            backupManager.scheduleAutoBackup(debounceMs = 2500L)
        }
    }

    fun setSelectedFont(fontKey: String) {
        viewModelScope.launch {
            preferences.setSelectedFontKey(fontKey)
            backupManager.scheduleAutoBackup()
        }
    }

    fun setHighlightSavedWords(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setHighlightSavedWords(enabled)
            backupManager.scheduleAutoBackup()
        }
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
        private val noteRepository: NoteRepository,
        private val backupManager: BackupFolderManager,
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
                noteRepository = noteRepository,
                backupManager = backupManager,
                preferences = preferences,
                groqClient = groqClient,
                fontManager = fontManager
            ) as T
        }
    }
}
