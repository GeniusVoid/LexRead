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
import com.example.reader.ReaderBlock
import com.example.reader.TappedWordContext
import com.example.reader.WordContextExtractor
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

enum class AnnotationMode {
    OFF,
    SENTENCE,
    PARAGRAPH_NOTE,
    CUSTOM_SELECT
}

data class ScrollRequest(
    val chapterIndex: Int,
    val blockIndex: Int,
    val scrollOffset: Int = 0,
    val requestId: Long = System.nanoTime()
)

data class ActiveTextSelection(
    val chapterIndex: Int,
    val blockIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val plainText: String,
    val awaitingSecondTap: Boolean = false,
    val editingHighlightId: Long? = null
) {
    val snippet: String
        get() {
            if (plainText.isBlank()) return ""
            val s = startOffset.coerceIn(0, plainText.length)
            val e = endOffset.coerceIn(s, plainText.length)
            return plainText.substring(s, e).trim()
        }
}

data class LineNoteTarget(
    val chapterIndex: Int,
    val blockIndex: Int,
    val lineSnippet: String,
    val startOffset: Int = -1,
    val endOffset: Int = -1,
    val highlightColor: String = LineNoteEntity.COLOR_AMBER,
    val customTag: String = "",
    val anchorPrefix: String = "",
    val anchorSuffix: String = "",
    val existingNote: LineNoteEntity? = null
)

data class ReaderSnackbarEvent(
    val message: String,
    val canUndoDelete: Boolean = false,
    val eventId: Long = System.nanoTime()
)

sealed interface LookupSheetState {
    data object Hidden : LookupSheetState
    data class Loading(
        val word: String,
        val sentence: String,
        val chapterIndex: Int = 0,
        val blockIndex: Int = 0,
        val wordStart: Int = -1,
        val wordEnd: Int = -1
    ) : LookupSheetState

    data class Ready(
        val entry: VocabEntity,
        val fromCache: Boolean,
        val justSaved: Boolean,
        val isRedefining: Boolean = false,
        val usedBackupKeyNumber: Int? = null,
        val chapterIndex: Int = 0,
        val blockIndex: Int = 0,
        val wordStart: Int = -1,
        val wordEnd: Int = -1,
        val currentSentence: String = ""
    ) : LookupSheetState

    data class Error(
        val word: String,
        val sentence: String,
        val message: String,
        val isMissingKey: Boolean,
        val chapterIndex: Int = 0,
        val blockIndex: Int = 0,
        val wordStart: Int = -1,
        val wordEnd: Int = -1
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
    val annotationMode: AnnotationMode = AnnotationMode.OFF,
    val activeHighlightColor: String = LineNoteEntity.COLOR_AMBER,
    val activeSelection: ActiveTextSelection? = null,
    val selectedHighlight: LineNoteEntity? = null,
    val editingNoteTarget: LineNoteTarget? = null,
    val contentsInitialTab: ContentsTab = ContentsTab.CHAPTERS,
    val lookupState: LookupSheetState = LookupSheetState.Hidden,
    val fontMessage: String? = null,
    val snackbarEvent: ReaderSnackbarEvent? = null
) {
    val noteModeEnabled: Boolean
        get() = annotationMode != AnnotationMode.OFF
}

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

    /** Exclusive whole-block/line notes (startOffset < 0). */
    val blockNotesByKey: StateFlow<Map<Pair<Int, Int>, LineNoteEntity>> = notesForBook
        .map { list ->
            list.filter { it.startOffset < 0 }
                .associateBy { it.chapterIndex to it.blockIndex }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    /** User-defined character-range highlights within each block (startOffset >= 0). */
    val highlightsByBlockKey: StateFlow<Map<Pair<Int, Int>, List<LineNoteEntity>>> = notesForBook
        .map { list ->
            list.filter { it.isSpanHighlight }
                .groupBy { it.chapterIndex to it.blockIndex }
                .mapValues { (_, items) -> items.sortedBy { it.startOffset } }
        }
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
    private var lastDeletedNote: LineNoteEntity? = null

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
                launch { reanchorNotesIfNeeded(parsed) }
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

    /**
     * Self-heals block/offset anchors if a cache rebuild or parser change shifted blocks.
     */
    private suspend fun reanchorNotesIfNeeded(parsed: ParsedBook) {
        val notes = noteRepository.observeNotesForBook(bookId).first()
        if (notes.isEmpty()) return
        val updates = mutableListOf<LineNoteEntity>()
        notes.forEach { note ->
            val snippet = note.lineSnippet.trim()
            if (snippet.length < 12) return@forEach
            val chapter = parsed.chapters.getOrNull(note.chapterIndex) ?: return@forEach
            val currentBlockText = blockPlainText(chapter.blocks.getOrNull(note.blockIndex))
            val probe = snippet.take(40)
            if (currentBlockText.contains(probe)) {
                if (note.isSpanHighlight) {
                    val safeStart = note.startOffset.coerceIn(0, currentBlockText.length)
                    val safeEnd = note.endOffset.coerceIn(safeStart, currentBlockText.length)
                    if (!currentBlockText.substring(safeStart, safeEnd).contains(probe.take(20))) {
                        val found = currentBlockText.indexOf(snippet).takeIf { it >= 0 }
                            ?: currentBlockText.indexOf(probe)
                        if (found >= 0) {
                            val newEnd = (found + snippet.length).coerceAtMost(currentBlockText.length)
                            updates.add(note.copy(startOffset = found, endOffset = newEnd))
                        }
                    }
                }
                return@forEach
            }
            // Search same chapter for matching block
            val matchIdx = chapter.blocks.indexOfFirst { blockPlainText(it).contains(probe) }
            if (matchIdx >= 0) {
                val matchedText = blockPlainText(chapter.blocks[matchIdx])
                if (note.isSpanHighlight) {
                    val found = matchedText.indexOf(snippet).takeIf { it >= 0 }
                        ?: matchedText.indexOf(probe)
                    val newEnd = if (found >= 0) (found + snippet.length).coerceAtMost(matchedText.length) else -1
                    updates.add(note.copy(blockIndex = matchIdx, startOffset = found, endOffset = newEnd))
                } else {
                    updates.add(note.copy(blockIndex = matchIdx))
                }
            }
        }
        if (updates.isNotEmpty()) {
            noteRepository.saveAll(updates)
        }
    }

    private fun blockPlainText(block: ReaderBlock?): String = when (block) {
        is ReaderBlock.Heading -> block.plainText
        is ReaderBlock.Paragraph -> block.plainText
        is ReaderBlock.Quote -> block.plainText
        is ReaderBlock.ListItem -> block.plainText
        is ReaderBlock.CodeBlock -> block.code
        else -> ""
    }

    fun blockTextAt(chapterIndex: Int, blockIndex: Int): String {
        val chapter = _uiState.value.parsedBook?.chapters?.getOrNull(chapterIndex) ?: return ""
        return blockPlainText(chapter.blocks.getOrNull(blockIndex))
    }

    fun toggleChrome() {
        _uiState.update { it.copy(chromeVisible = !it.chromeVisible, selectedHighlight = null) }
    }

    fun toggleNoteMode() {
        val current = _uiState.value.annotationMode
        val next = if (current == AnnotationMode.OFF) AnnotationMode.SENTENCE else AnnotationMode.OFF
        _uiState.update {
            it.copy(
                annotationMode = next,
                activeSelection = null,
                selectedHighlight = null
            )
        }
    }

    fun setAnnotationMode(mode: AnnotationMode) {
        _uiState.update {
            it.copy(
                annotationMode = mode,
                activeSelection = if (mode == AnnotationMode.CUSTOM_SELECT) it.activeSelection else null,
                selectedHighlight = null
            )
        }
    }

    fun setActiveHighlightColor(colorKey: String) {
        _uiState.update { it.copy(activeHighlightColor = colorKey) }
    }

    fun selectExistingHighlight(note: LineNoteEntity?) {
        _uiState.update {
            it.copy(
                selectedHighlight = note,
                activeSelection = null
            )
        }
    }

    fun startCustomSelection(
        chapterIndex: Int,
        blockIndex: Int,
        startOffset: Int,
        endOffset: Int,
        plainText: String,
        awaitingSecondTap: Boolean = false,
        editingHighlightId: Long? = null
    ) {
        if (plainText.isBlank()) return
        val s = startOffset.coerceIn(0, plainText.lastIndex)
        val e = endOffset.coerceIn(s + 1, plainText.length)
        _uiState.update {
            it.copy(
                selectedHighlight = null,
                activeSelection = ActiveTextSelection(
                    chapterIndex = chapterIndex,
                    blockIndex = blockIndex,
                    startOffset = s,
                    endOffset = e,
                    plainText = plainText,
                    awaitingSecondTap = awaitingSecondTap,
                    editingHighlightId = editingHighlightId
                )
            )
        }
    }

    fun updateActiveSelectionRange(startOffset: Int, endOffset: Int, awaitingSecondTap: Boolean = false) {
        _uiState.update { state ->
            val sel = state.activeSelection ?: return@update state
            if (sel.plainText.isBlank()) return@update state
            val rawS = startOffset.coerceIn(0, sel.plainText.lastIndex)
            val rawE = endOffset.coerceIn(0, sel.plainText.length)
            val s = minOf(rawS, rawE).coerceIn(0, sel.plainText.lastIndex)
            val e = maxOf(rawS, rawE).coerceIn(s + 1, sel.plainText.length)
            state.copy(
                activeSelection = sel.copy(
                    startOffset = s,
                    endOffset = e,
                    awaitingSecondTap = awaitingSecondTap
                )
            )
        }
    }

    fun clearActiveSelection() {
        _uiState.update { it.copy(activeSelection = null) }
    }

    fun openHighlightNoteFromSelection(colorKey: String? = null) {
        val sel = _uiState.value.activeSelection ?: return
        val existing = sel.editingHighlightId?.let { id -> notesForBook.value.firstOrNull { it.id == id } }
        val chosenColor = colorKey ?: existing?.highlightColor?.ifBlank { null } ?: _uiState.value.activeHighlightColor
        val (prefix, suffix) = WordContextExtractor.extractAnchor(sel.plainText, sel.startOffset, sel.endOffset)
        _uiState.update {
            it.copy(
                activeSelection = null,
                selectedHighlight = null,
                activeHighlightColor = chosenColor,
                editingNoteTarget = LineNoteTarget(
                    chapterIndex = sel.chapterIndex,
                    blockIndex = sel.blockIndex,
                    lineSnippet = sel.snippet.take(400),
                    startOffset = sel.startOffset,
                    endOffset = sel.endOffset,
                    highlightColor = chosenColor,
                    customTag = existing?.customTag.orEmpty(),
                    anchorPrefix = prefix,
                    anchorSuffix = suffix,
                    existingNote = existing
                )
            )
        }
    }

    fun saveHighlightFromSelection(colorKey: String = _uiState.value.activeHighlightColor) {
        val sel = _uiState.value.activeSelection ?: return
        val existingId = sel.editingHighlightId
        _uiState.update {
            it.copy(
                activeSelection = null,
                activeHighlightColor = colorKey
            )
        }
        if (existingId != null) {
            val existing = notesForBook.value.firstOrNull { it.id == existingId }
            if (existing != null) {
                val (prefix, suffix) = WordContextExtractor.extractAnchor(sel.plainText, sel.startOffset, sel.endOffset)
                val updated = existing.copy(
                    startOffset = sel.startOffset,
                    endOffset = sel.endOffset,
                    lineSnippet = sel.snippet.take(400),
                    highlightColor = colorKey,
                    anchorPrefix = prefix,
                    anchorSuffix = suffix,
                    entryType = LineNoteEntity.resolveEntryType(existing.noteText, colorKey, sel.startOffset),
                    updatedAt = System.currentTimeMillis()
                )
                viewModelScope.launch {
                    noteRepository.saveNote(updated)
                    backupManager.scheduleAutoBackup()
                    postSnackbar("Highlight updated")
                }
                return
            }
        }
        saveQuickHighlight(
            chapterIndex = sel.chapterIndex,
            blockIndex = sel.blockIndex,
            startOffset = sel.startOffset,
            endOffset = sel.endOffset,
            plainText = sel.plainText,
            colorKey = colorKey
        )
    }

    fun saveQuickHighlight(
        chapterIndex: Int,
        blockIndex: Int,
        startOffset: Int,
        endOffset: Int,
        plainText: String,
        colorKey: String = _uiState.value.activeHighlightColor
    ) {
        if (plainText.isBlank()) return
        val s = startOffset.coerceIn(0, plainText.lastIndex)
        val e = endOffset.coerceIn(s + 1, plainText.length)
        val snippet = plainText.substring(s, e).trim().take(400)
        if (snippet.isBlank()) return

        // If an identical highlight already exists, recolor it rather than creating a duplicate
        val existing = highlightsByBlockKey.value[chapterIndex to blockIndex]
            ?.firstOrNull { it.startOffset == s && it.endOffset == e }
        val (prefix, suffix) = WordContextExtractor.extractAnchor(plainText, s, e)
        val bookTitle = _uiState.value.book?.title ?: "Book"
        val now = System.currentTimeMillis()

        val entity = if (existing != null) {
            existing.copy(
                highlightColor = colorKey,
                entryType = LineNoteEntity.resolveEntryType(existing.noteText, colorKey, s),
                updatedAt = now
            )
        } else {
            LineNoteEntity(
                bookId = bookId,
                bookTitle = bookTitle,
                chapterIndex = chapterIndex,
                blockIndex = blockIndex,
                lineSnippet = snippet,
                noteText = "",
                createdAt = now,
                updatedAt = now,
                startOffset = s,
                endOffset = e,
                highlightColor = colorKey,
                entryType = LineNoteEntity.TYPE_HIGHLIGHT,
                anchorPrefix = prefix,
                anchorSuffix = suffix
            )
        }
        _uiState.update { it.copy(activeHighlightColor = colorKey, selectedHighlight = null) }
        viewModelScope.launch {
            noteRepository.saveNote(entity)
            backupManager.scheduleAutoBackup()
            postSnackbar(
                if (existing != null) "Color changed to ${LineNoteEntity.colorLabel(colorKey)}"
                else "Highlighted (${LineNoteEntity.colorLabel(colorKey)})"
            )
        }
    }

    fun updateHighlightColor(noteId: Long, colorKey: String) {
        _uiState.update { state ->
            state.copy(
                activeHighlightColor = colorKey,
                selectedHighlight = state.selectedHighlight?.takeIf { it.id == noteId }?.copy(highlightColor = colorKey)
            )
        }
        viewModelScope.launch {
            val existing = noteRepository.findById(noteId) ?: return@launch
            noteRepository.saveNote(
                existing.copy(
                    highlightColor = colorKey,
                    entryType = LineNoteEntity.resolveEntryType(existing.noteText, colorKey, existing.startOffset),
                    updatedAt = System.currentTimeMillis()
                )
            )
            backupManager.scheduleAutoBackup()
        }
    }

    fun removeNoteTextKeepHighlight(noteId: Long) {
        _uiState.update { it.copy(editingNoteTarget = null, selectedHighlight = null) }
        viewModelScope.launch {
            val existing = noteRepository.findById(noteId) ?: return@launch
            val color = existing.highlightColor.ifBlank { _uiState.value.activeHighlightColor }
            noteRepository.saveNote(
                existing.copy(
                    noteText = "",
                    highlightColor = color,
                    entryType = LineNoteEntity.TYPE_HIGHLIGHT,
                    updatedAt = System.currentTimeMillis()
                )
            )
            backupManager.scheduleAutoBackup()
            postSnackbar("Note removed — highlight kept")
        }
    }

    fun openLineNoteEditor(
        chapterIndex: Int,
        blockIndex: Int,
        lineSnippet: String,
        startOffset: Int = -1,
        endOffset: Int = -1,
        existingNote: LineNoteEntity? = null
    ) {
        val currentState = _uiState.value
        val blockText = blockTextAt(chapterIndex, blockIndex)
        val safeSnippet = when {
            existingNote != null -> existingNote.lineSnippet
            startOffset >= 0 && endOffset > startOffset && blockText.isNotEmpty() -> {
                blockText.substring(startOffset.coerceIn(0, blockText.length), endOffset.coerceIn(0, blockText.length)).trim()
            }
            blockText.isNotBlank() -> blockText
            else -> lineSnippet
        }.take(400)
        val (prefix, suffix) = if (startOffset >= 0 && endOffset > startOffset && blockText.isNotEmpty()) {
            WordContextExtractor.extractAnchor(blockText, startOffset, endOffset)
        } else "" to ""

        val resolvedExisting = existingNote ?: if (startOffset < 0) {
            blockNotesByKey.value[chapterIndex to blockIndex]
        } else null

        if (resolvedExisting == null && startOffset < 0) {
            // Fallback to Room query in case WhileSubscribed(5000) StateFlow hasn't emitted yet
            viewModelScope.launch {
                val fromDb = noteRepository.findNoteAt(bookId, chapterIndex, blockIndex)
                _uiState.update {
                    it.copy(
                        selectedHighlight = null,
                        activeSelection = null,
                        editingNoteTarget = LineNoteTarget(
                            chapterIndex = chapterIndex,
                            blockIndex = blockIndex,
                            lineSnippet = fromDb?.lineSnippet ?: safeSnippet,
                            startOffset = fromDb?.startOffset ?: -1,
                            endOffset = fromDb?.endOffset ?: -1,
                            highlightColor = fromDb?.highlightColor ?: currentState.activeHighlightColor,
                            customTag = fromDb?.customTag.orEmpty(),
                            anchorPrefix = fromDb?.anchorPrefix ?: prefix,
                            anchorSuffix = fromDb?.anchorSuffix ?: suffix,
                            existingNote = fromDb
                        )
                    )
                }
            }
            return
        }

        _uiState.update {
            it.copy(
                selectedHighlight = null,
                activeSelection = null,
                editingNoteTarget = LineNoteTarget(
                    chapterIndex = chapterIndex,
                    blockIndex = blockIndex,
                    lineSnippet = safeSnippet,
                    startOffset = resolvedExisting?.startOffset ?: startOffset,
                    endOffset = resolvedExisting?.endOffset ?: endOffset,
                    highlightColor = resolvedExisting?.highlightColor?.ifBlank { null } ?: currentState.activeHighlightColor,
                    customTag = resolvedExisting?.customTag.orEmpty(),
                    anchorPrefix = resolvedExisting?.anchorPrefix ?: prefix,
                    anchorSuffix = resolvedExisting?.anchorSuffix ?: suffix,
                    existingNote = resolvedExisting
                )
            )
        }
    }

    fun openNoteForLookupWord(chapterIndex: Int, blockIndex: Int, wordStart: Int, wordEnd: Int, fallbackSentence: String) {
        val blockText = blockTextAt(chapterIndex, blockIndex)
        if (blockText.isNotBlank() && wordStart >= 0 && wordEnd > wordStart) {
            val range = WordContextExtractor.extractSentenceRange(blockText, wordStart, wordEnd)
            val s = range.first
            val e = (range.last + 1).coerceAtMost(blockText.length)
            openLineNoteEditor(
                chapterIndex = chapterIndex,
                blockIndex = blockIndex,
                lineSnippet = blockText.substring(s, e).trim(),
                startOffset = s,
                endOffset = e
            )
        } else {
            openLineNoteEditor(chapterIndex, blockIndex, fallbackSentence)
        }
    }

    fun highlightSentenceForLookupWord(
        chapterIndex: Int,
        blockIndex: Int,
        wordStart: Int,
        wordEnd: Int,
        colorKey: String = _uiState.value.activeHighlightColor
    ) {
        val blockText = blockTextAt(chapterIndex, blockIndex)
        if (blockText.isBlank()) return
        val range = if (wordStart >= 0 && wordEnd > wordStart) {
            WordContextExtractor.extractSentenceRange(blockText, wordStart, wordEnd)
        } else {
            0 until blockText.length
        }
        val s = range.first
        val e = (range.last + 1).coerceAtMost(blockText.length)
        saveQuickHighlight(chapterIndex, blockIndex, s, e, blockText, colorKey)
    }

    fun startSelectSpanFromLookupWord(
        chapterIndex: Int,
        blockIndex: Int,
        wordStart: Int,
        wordEnd: Int
    ) {
        val blockText = blockTextAt(chapterIndex, blockIndex)
        if (blockText.isBlank()) return
        val range = if (wordStart >= 0 && wordEnd > wordStart) {
            WordContextExtractor.extractSentenceRange(blockText, wordStart, wordEnd)
        } else {
            0 until blockText.length
        }
        val s = range.first
        val e = (range.last + 1).coerceAtMost(blockText.length)
        startCustomSelection(
            chapterIndex = chapterIndex,
            blockIndex = blockIndex,
            startOffset = s,
            endOffset = e,
            plainText = blockText,
            awaitingSecondTap = false
        )
    }

    fun dismissLineNoteEditor() {
        _uiState.update { it.copy(editingNoteTarget = null) }
    }

    fun saveLineNote(
        noteText: String,
        colorKey: String = _uiState.value.editingNoteTarget?.highlightColor ?: _uiState.value.activeHighlightColor,
        customTag: String = _uiState.value.editingNoteTarget?.customTag.orEmpty()
    ) {
        val target = _uiState.value.editingNoteTarget ?: return
        val cleaned = noteText.trim()
        val isSpan = target.startOffset >= 0 && target.endOffset > target.startOffset
        val effectiveColor = if (isSpan) colorKey.ifBlank { LineNoteEntity.COLOR_AMBER } else colorKey

        // Synchronously clear editor target to prevent double-tap duplicate inserts
        _uiState.update {
            it.copy(
                editingNoteTarget = null,
                activeHighlightColor = effectiveColor.ifBlank { it.activeHighlightColor }
            )
        }

        if (cleaned.isEmpty() && !isSpan && effectiveColor.isBlank()) {
            target.existingNote?.let { deleteLineNote(it.id) }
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
            updatedAt = now,
            startOffset = target.startOffset,
            endOffset = target.endOffset,
            highlightColor = effectiveColor,
            entryType = LineNoteEntity.resolveEntryType(cleaned, effectiveColor, target.startOffset),
            customTag = customTag.trim(),
            anchorPrefix = target.anchorPrefix,
            anchorSuffix = target.anchorSuffix
        )
        viewModelScope.launch {
            noteRepository.saveNote(entity)
            backupManager.scheduleAutoBackup()
            postSnackbar(if (cleaned.isEmpty()) "Highlight saved" else "Note saved")
        }
    }

    fun deleteLineNote(id: Long) {
        _uiState.update { it.copy(editingNoteTarget = null, selectedHighlight = null) }
        viewModelScope.launch {
            val snapshot = noteRepository.findById(id)
            if (snapshot != null) {
                lastDeletedNote = snapshot
            }
            noteRepository.deleteById(id)
            backupManager.scheduleAutoBackup()
            postSnackbar(
                message = if (snapshot?.isHighlightOnly == true) "Highlight deleted" else "Note deleted",
                canUndoDelete = snapshot != null
            )
        }
    }

    fun undoDeleteNote() {
        val restored = lastDeletedNote ?: return
        lastDeletedNote = null
        viewModelScope.launch {
            noteRepository.saveNote(restored.copy(id = 0L, updatedAt = System.currentTimeMillis()))
            backupManager.scheduleAutoBackup()
            postSnackbar("Restored")
        }
    }

    private fun postSnackbar(message: String, canUndoDelete: Boolean = false) {
        _uiState.update {
            it.copy(
                snackbarEvent = ReaderSnackbarEvent(
                    message = message,
                    canUndoDelete = canUndoDelete
                )
            )
        }
    }

    fun clearSnackbarEvent() {
        _uiState.update { it.copy(snackbarEvent = null) }
    }

    fun openBookNotesSheet() {
        _uiState.update { it.copy(showBookNotesSheet = true, selectedHighlight = null) }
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
        _uiState.update {
            it.copy(
                pdfViewMode = next,
                annotationMode = if (next == PdfViewMode.ORIGINAL) AnnotationMode.OFF else it.annotationMode,
                activeSelection = null,
                selectedHighlight = null
            )
        }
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
                progressPercent = progress,
                activeSelection = null,
                selectedHighlight = null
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
                        selectedHighlight = null,
                        lookupState = LookupSheetState.Ready(
                            entry = cached,
                            fromCache = true,
                            justSaved = false,
                            chapterIndex = chapterIndex,
                            blockIndex = blockIndex,
                            wordStart = context.startIndex,
                            wordEnd = context.endIndex,
                            currentSentence = context.sourceSentence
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
                blockIndex = blockIndex,
                wordStart = context.startIndex,
                wordEnd = context.endIndex
            )
        }
    }

    fun redefineWithGroq(
        word: String,
        sentence: String,
        existingId: Long?,
        chapterIndex: Int = _uiState.value.currentChapterIndex,
        blockIndex: Int = lastKnownBlockIndex,
        wordStart: Int = -1,
        wordEnd: Int = -1
    ) {
        lookupJob?.cancel()
        lookupJob = viewModelScope.launch {
            val current = _uiState.value.lookupState
            if (current is LookupSheetState.Ready) {
                _uiState.update { it.copy(lookupState = current.copy(isRedefining = true)) }
            }
            fetchFromGroqAndSave(
                word = word,
                sentence = sentence,
                replaceExistingId = existingId,
                chapterIndex = chapterIndex,
                blockIndex = blockIndex,
                wordStart = wordStart,
                wordEnd = wordEnd
            )
        }
    }

    private suspend fun fetchFromGroqAndSave(
        word: String,
        sentence: String,
        replaceExistingId: Long?,
        chapterIndex: Int,
        blockIndex: Int,
        wordStart: Int,
        wordEnd: Int
    ) {
        _uiState.update {
            if (it.lookupState is LookupSheetState.Ready && replaceExistingId != null) {
                it
            } else {
                it.copy(
                    lookupState = LookupSheetState.Loading(
                        word = word,
                        sentence = sentence,
                        chapterIndex = chapterIndex,
                        blockIndex = blockIndex,
                        wordStart = wordStart,
                        wordEnd = wordEnd
                    )
                )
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
                            blockIndex = blockIndex,
                            wordStart = wordStart,
                            wordEnd = wordEnd,
                            currentSentence = sentence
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
                            blockIndex = blockIndex,
                            wordStart = wordStart,
                            wordEnd = wordEnd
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
