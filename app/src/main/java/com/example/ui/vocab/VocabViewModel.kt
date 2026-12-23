package com.example.ui.vocab

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupFolderManager
import com.example.data.local.PreferencesManager
import com.example.data.local.SavedPracticeSession
import com.example.data.local.VocabEntity
import com.example.data.remote.GroqApiClient
import com.example.data.remote.GroqResult
import com.example.data.repository.VocabRepository
import com.example.reader.VocabExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PracticeMode {
    NONE,
    FLASHCARDS,
    FILL_BLANK,
    AI_COACH
}

enum class VocabStatusFilter(val label: String) {
    ALL("All"),
    DUE("Due Now"),
    NOT_LEARNED("Not Learned"),
    STRUGGLING("Struggling"),
    NEW("New"),
    PINNED("Pinned"),
    MASTERED("Mastered")
}

enum class VocabSortOrder(val label: String) {
    PRIORITY("Priority"),
    NEWEST("Newest"),
    OLDEST("Oldest"),
    MOST_MISSED("Most Missed"),
    A_TO_Z("A–Z")
}

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    CSV("csv", "text/csv", "CSV Spreadsheet"),
    JSON("json", "application/json", "JSON Backup"),
    ANKI("txt", "text/plain", "Anki Import (.txt)")
}

data class ActivePracticeDeck(
    val mode: PracticeMode,
    val items: List<VocabEntity>,
    val initialIndex: Int = 0,
    val initialMissedIds: List<Long> = emptyList(),
    val label: String = ""
)

data class AiFilterBannerState(
    val query: String,
    val summary: String,
    val matchedIds: Set<Long>,
    val suggestedTag: String
)

data class VocabUiState(
    val allItems: List<VocabEntity> = emptyList(),
    val filteredItems: List<VocabEntity> = emptyList(),
    val bookTitles: List<String> = emptyList(),
    val customTags: List<String> = emptyList(),
    val selectedBook: String? = null,
    val selectedTag: String? = null,
    val statusFilter: VocabStatusFilter = VocabStatusFilter.ALL,
    val sortOrder: VocabSortOrder = VocabSortOrder.PRIORITY,
    val statusCounts: Map<VocabStatusFilter, Int> = emptyMap(),
    val searchQuery: String = "",
    val aiSearchMode: Boolean = false,
    val isAiFiltering: Boolean = false,
    val aiFilter: AiFilterBannerState? = null,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val masteredCount: Int = 0,
    val learningCount: Int = 0,
    val batchSize: Int = 20, // 0 = All
    val requeueMissed: Boolean = false,
    val practiceMode: PracticeMode = PracticeMode.NONE,
    val activeDeck: ActivePracticeDeck? = null,
    val savedSession: SavedPracticeSession? = null,
    val fetchingGeneralForId: Long? = null,
    val statusMessage: String? = null,
    val lastDeleted: VocabEntity? = null
)

class VocabViewModel(
    private val vocabRepository: VocabRepository,
    private val backupManager: BackupFolderManager,
    private val preferences: PreferencesManager,
    private val groqClient: GroqApiClient
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedBook = MutableStateFlow<String?>(null)
    private val _selectedTag = MutableStateFlow<String?>(null)
    private val _statusFilter = MutableStateFlow(VocabStatusFilter.ALL)
    private val _sortOrder = MutableStateFlow(VocabSortOrder.PRIORITY)
    private val _aiSearchMode = MutableStateFlow(false)
    private val _isAiFiltering = MutableStateFlow(false)
    private val _aiFilter = MutableStateFlow<AiFilterBannerState?>(null)
    private val _isSelectionMode = MutableStateFlow(false)
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _activeDeck = MutableStateFlow<ActivePracticeDeck?>(null)
    private val _fetchingGeneralForId = MutableStateFlow<Long?>(null)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _lastDeleted = MutableStateFlow<VocabEntity?>(null)

    private data class FilterState(
        val query: String,
        val book: String?,
        val tag: String?,
        val status: VocabStatusFilter,
        val sort: VocabSortOrder
    )

    private data class AiState(
        val aiMode: Boolean,
        val isFiltering: Boolean,
        val banner: AiFilterBannerState?
    )

    private data class SessionUiState(
        val deck: ActivePracticeDeck?,
        val selectionMode: Boolean,
        val selectedIds: Set<Long>,
        val fetchingId: Long?,
        val msg: String?,
        val deleted: VocabEntity?
    )

    private val filterFlow = combine(
        _searchQuery,
        _selectedBook,
        _selectedTag,
        _statusFilter,
        _sortOrder
    ) { q, book, tag, status, sort -> FilterState(q, book, tag, status, sort) }

    private val aiFlow = combine(_aiSearchMode, _isAiFiltering, _aiFilter) { m, loading, banner ->
        AiState(m, loading, banner)
    }

    private val sessionUiFlow = combine(
        _activeDeck,
        _isSelectionMode,
        _selectedIds,
        combine(_fetchingGeneralForId, _statusMessage, _lastDeleted) { f, m, d -> Triple(f, m, d) }
    ) { deck, selMode, selIds, (fetchId, msg, deleted) ->
        SessionUiState(deck, selMode, selIds, fetchId, msg, deleted)
    }

    private val prefsFlow = combine(
        preferences.practiceBatchSize,
        preferences.flashcardRequeueMissed,
        preferences.savedPracticeSession
    ) { batch, requeue, saved -> Triple(batch, requeue, saved) }

    val uiState: StateFlow<VocabUiState> = combine(
        vocabRepository.allVocab,
        vocabRepository.distinctBookTitles,
        filterFlow,
        aiFlow,
        combine(sessionUiFlow, prefsFlow) { s, p -> s to p }
    ) { items, titles, filter, ai, (sessionUi, prefs) ->
        val now = System.currentTimeMillis()
        val counts = mapOf(
            VocabStatusFilter.ALL to items.size,
            VocabStatusFilter.DUE to items.count { it.isDueForReview(now) },
            VocabStatusFilter.NOT_LEARNED to items.count { it.masteryLevel == 0 },
            VocabStatusFilter.STRUGGLING to items.count { it.isStruggling },
            VocabStatusFilter.NEW to items.count { it.isNew },
            VocabStatusFilter.PINNED to items.count { it.isPinned },
            VocabStatusFilter.MASTERED to items.count { it.masteryLevel >= 1 }
        )
        val distinctTags = items.mapNotNull { it.customTag.trim().takeIf(String::isNotEmpty) }.distinct().sorted()

        val q = if (ai.aiMode) "" else filter.query.trim().lowercase()
        val activeAiIds = ai.banner?.matchedIds

        val filtered = items.filter { entry ->
            val matchesAi = activeAiIds == null || entry.id in activeAiIds
            val matchesBook = filter.book == null || entry.bookTitle == filter.book
            val matchesTag = filter.tag == null || entry.customTag.equals(filter.tag, ignoreCase = true)
            val matchesStatus = when (filter.status) {
                VocabStatusFilter.ALL -> true
                VocabStatusFilter.DUE -> entry.isDueForReview(now)
                VocabStatusFilter.NOT_LEARNED -> entry.masteryLevel == 0
                VocabStatusFilter.STRUGGLING -> entry.isStruggling
                VocabStatusFilter.NEW -> entry.isNew
                VocabStatusFilter.PINNED -> entry.isPinned
                VocabStatusFilter.MASTERED -> entry.masteryLevel >= 1
            }
            val matchesQuery = q.isEmpty() ||
                entry.word.lowercase().contains(q) ||
                entry.englishMeaning.lowercase().contains(q) ||
                entry.generalMeaning.lowercase().contains(q) ||
                entry.hindiMeaning.lowercase().contains(q) ||
                entry.customTag.lowercase().contains(q) ||
                entry.sourceSentence.lowercase().contains(q)
            matchesAi && matchesBook && matchesTag && matchesStatus && matchesQuery
        }.let { list ->
            when (filter.sort) {
                VocabSortOrder.PRIORITY -> list.sortedWith(
                    compareByDescending<VocabEntity> { it.isPinned }
                        .thenByDescending { it.isStruggling }
                        .thenByDescending { it.isDueForReview(now) }
                        .thenBy { it.masteryLevel }
                        .thenByDescending { it.lapsesCount }
                        .thenByDescending { it.createdAt }
                )
                VocabSortOrder.NEWEST -> list.sortedByDescending { it.createdAt }
                VocabSortOrder.OLDEST -> list.sortedBy { it.createdAt }
                VocabSortOrder.MOST_MISSED -> list.sortedWith(
                    compareByDescending<VocabEntity> { it.lapsesCount }.thenBy { it.masteryLevel }
                )
                VocabSortOrder.A_TO_Z -> list.sortedBy { it.word.lowercase() }
            }
        }

        val validSelection = sessionUi.selectedIds.intersect(items.map { it.id }.toSet())
        val mastered = items.count { it.masteryLevel >= 1 }
        VocabUiState(
            allItems = items,
            filteredItems = filtered,
            bookTitles = titles,
            customTags = distinctTags,
            selectedBook = filter.book?.takeIf { it in titles },
            selectedTag = filter.tag?.takeIf { t -> distinctTags.any { it.equals(t, ignoreCase = true) } },
            statusFilter = filter.status,
            sortOrder = filter.sort,
            statusCounts = counts,
            searchQuery = filter.query,
            aiSearchMode = ai.aiMode,
            isAiFiltering = ai.isFiltering,
            aiFilter = ai.banner,
            isSelectionMode = sessionUi.selectionMode && validSelection.isNotEmpty(),
            selectedIds = validSelection,
            masteredCount = mastered,
            learningCount = items.size - mastered,
            batchSize = prefs.first,
            requeueMissed = prefs.second,
            practiceMode = sessionUi.deck?.mode ?: PracticeMode.NONE,
            activeDeck = sessionUi.deck,
            savedSession = prefs.third,
            fetchingGeneralForId = sessionUi.fetchingId,
            statusMessage = sessionUi.msg,
            lastDeleted = sessionUi.deleted
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VocabUiState()
    )

    // ----- Filters & Search -----
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleAiSearchMode() {
        val next = !_aiSearchMode.value
        _aiSearchMode.value = next
        if (!next) {
            _aiFilter.value = null
        }
    }

    fun runAiFilter(queryOverride: String? = null) {
        val query = (queryOverride ?: _searchQuery.value).trim()
        if (query.isEmpty()) return
        if (queryOverride != null) _searchQuery.value = query
        val all = uiState.value.allItems
        if (all.isEmpty()) return

        viewModelScope.launch {
            _isAiFiltering.value = true
            _aiSearchMode.value = true
            val settings = preferences.groqSettings.first()
            when (
                val res = groqClient.filterVocabWithAi(
                    apiKeys = settings.activeKeys,
                    modelId = settings.activeModelId,
                    query = query,
                    items = all
                )
            ) {
                is GroqResult.Success -> {
                    val data = res.data
                    _aiFilter.value = AiFilterBannerState(
                        query = query,
                        summary = data.summary,
                        matchedIds = data.matchedIds.toSet(),
                        suggestedTag = data.suggestedTag
                    )
                    if (data.matchedIds.isEmpty()) {
                        _statusMessage.value = "AI found no matches for \"$query\""
                    }
                }
                is GroqResult.Error -> {
                    _statusMessage.value = res.message
                }
            }
            _isAiFiltering.value = false
        }
    }

    fun clearAiFilter() {
        _aiFilter.value = null
        _aiSearchMode.value = false
        _searchQuery.value = ""
    }

    fun selectBookFilter(bookTitle: String?) {
        _selectedBook.value = bookTitle
    }

    fun selectTagFilter(tag: String?) {
        _selectedTag.value = tag
    }

    fun selectStatusFilter(filter: VocabStatusFilter) {
        _statusFilter.value = filter
    }

    fun setSortOrder(order: VocabSortOrder) {
        _sortOrder.value = order
    }

    fun setBatchSize(size: Int) {
        viewModelScope.launch {
            preferences.setPracticeBatchSize(size)
        }
    }

    fun setRequeueMissed(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setFlashcardRequeueMissed(enabled)
        }
    }

    // ----- Multi-select Focus Mode -----
    fun toggleSelection(id: Long) {
        val next = _selectedIds.value.toMutableSet()
        if (!next.add(id)) next.remove(id)
        _selectedIds.value = next
        _isSelectionMode.value = next.isNotEmpty()
    }

    fun selectAllVisible() {
        val visibleIds = uiState.value.filteredItems.map { it.id }.toSet()
        if (visibleIds.isEmpty()) return
        _selectedIds.value = visibleIds
        _isSelectionMode.value = true
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
        _isSelectionMode.value = false
    }

    fun bulkSetPinned(ids: Set<Long>, pinned: Boolean) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { vocabRepository.setPinned(it, pinned) }
            backupManager.scheduleAutoBackup()
            _statusMessage.value = if (pinned) "Pinned ${ids.size} words for focus" else "Unpinned ${ids.size} words"
            clearSelection()
        }
    }

    fun bulkSetMastery(ids: Set<Long>, learned: Boolean) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val allMap = uiState.value.allItems.associateBy { it.id }
            ids.forEach { id ->
                allMap[id]?.let { vocabRepository.recordReviewResult(it, learned) }
            }
            backupManager.scheduleAutoBackup()
            _statusMessage.value = if (learned) "Marked ${ids.size} mastered" else "Moved ${ids.size} to Not Learned"
            clearSelection()
        }
    }

    fun bulkApplyTag(ids: Set<Long>, tag: String) {
        val clean = tag.trim()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { vocabRepository.setCustomTag(it, clean) }
            backupManager.scheduleAutoBackup()
            _statusMessage.value = if (clean.isEmpty()) "Cleared tags on ${ids.size} words" else "Tagged ${ids.size} words as \"$clean\""
            clearSelection()
        }
    }

    fun bulkDelete(ids: Set<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { vocabRepository.deleteById(it) }
            backupManager.scheduleAutoBackup()
            _statusMessage.value = "Removed ${ids.size} words"
            clearSelection()
        }
    }

    // ----- Practice Deck Launching & Session Resume -----
    fun startPractice(mode: PracticeMode, customItems: List<VocabEntity>? = null, label: String? = null) {
        val state = uiState.value
        val source = customItems ?: state.filteredItems.ifEmpty { state.allItems }
        if (source.isEmpty()) {
            _statusMessage.value = "No words match the current filter to practice."
            return
        }
        val capped = if (customItems != null || state.batchSize <= 0 || source.size <= state.batchSize) {
            source
        } else {
            source.take(state.batchSize)
        }
        val deckLabel = label ?: buildString {
            append(if (mode == PracticeMode.FLASHCARDS) "Flashcards" else if (mode == PracticeMode.FILL_BLANK) "Active Recall" else "AI Coach")
            if (state.statusFilter != VocabStatusFilter.ALL) append(" · ${state.statusFilter.label}")
        }
        _activeDeck.value = ActivePracticeDeck(
            mode = mode,
            items = capped,
            initialIndex = 0,
            initialMissedIds = emptyList(),
            label = deckLabel
        )
        clearSelection()
    }

    fun resumeSavedSession() {
        val saved = uiState.value.savedSession ?: return
        val map = uiState.value.allItems.associateBy { it.id }
        val restoredItems = saved.wordIds.mapNotNull { map[it] }
        if (restoredItems.isEmpty()) {
            discardSavedSession()
            return
        }
        val mode = when (saved.mode) {
            PracticeMode.FILL_BLANK.name -> PracticeMode.FILL_BLANK
            else -> PracticeMode.FLASHCARDS
        }
        _activeDeck.value = ActivePracticeDeck(
            mode = mode,
            items = restoredItems,
            initialIndex = saved.currentIndex.coerceIn(0, restoredItems.lastIndex),
            initialMissedIds = saved.missedIds,
            label = saved.label.ifBlank { "Resumed Session" }
        )
    }

    fun saveSessionProgress(mode: PracticeMode, wordIds: List<Long>, currentIndex: Int, missedIds: List<Long>, label: String) {
        viewModelScope.launch {
            preferences.savePracticeSession(
                SavedPracticeSession(
                    mode = mode.name,
                    wordIds = wordIds,
                    currentIndex = currentIndex,
                    missedIds = missedIds,
                    label = label,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun clearSavedSession() {
        viewModelScope.launch {
            preferences.clearPracticeSession()
        }
    }

    fun discardSavedSession() {
        viewModelScope.launch {
            preferences.clearPracticeSession()
            _statusMessage.value = "Saved session cleared"
        }
    }

    fun exitPractice() {
        _activeDeck.value = null
    }

    // ----- Individual Word Actions -----
    fun recordReview(entry: VocabEntity, learned: Boolean) {
        viewModelScope.launch {
            vocabRepository.recordReviewResult(entry, learned)
            backupManager.scheduleAutoBackup()
        }
    }

    fun restoreReviewSnapshot(snapshot: VocabEntity) {
        viewModelScope.launch {
            vocabRepository.restoreReviewSnapshot(snapshot)
            backupManager.scheduleAutoBackup()
        }
    }

    fun setMastery(id: Long, masteryLevel: Int) {
        viewModelScope.launch {
            vocabRepository.setMastery(id, masteryLevel)
            backupManager.scheduleAutoBackup()
        }
    }

    fun togglePinned(id: Long, isPinned: Boolean) {
        viewModelScope.launch {
            vocabRepository.setPinned(id, isPinned)
            backupManager.scheduleAutoBackup()
        }
    }

    fun setCustomTag(id: Long, tag: String) {
        viewModelScope.launch {
            vocabRepository.setCustomTag(id, tag)
            backupManager.scheduleAutoBackup()
        }
    }

    fun fetchGeneralMeaningForLegacyWord(entry: VocabEntity) {
        viewModelScope.launch {
            _fetchingGeneralForId.value = entry.id
            val settings = preferences.groqSettings.first()
            when (
                val res = groqClient.defineWordWithFailover(
                    apiKeys = settings.activeKeys,
                    modelId = settings.activeModelId,
                    word = entry.word,
                    contextSentence = entry.sourceSentence,
                    includeHindi = settings.includeHindiMeaning,
                    customSystemPrompt = settings.customSystemPrompt
                )
            ) {
                is GroqResult.Success -> {
                    vocabRepository.updateDefinitions(
                        id = entry.id,
                        generalMeaning = res.data.generalMeaning,
                        contextMeaning = res.data.contextMeaning.ifBlank { entry.englishMeaning },
                        contextNote = res.data.contextNote.ifBlank { entry.contextNote }
                    )
                    backupManager.scheduleAutoBackup()
                    _statusMessage.value = "Updated general meaning for \"${entry.word}\""
                }
                is GroqResult.Error -> {
                    _statusMessage.value = res.message
                }
            }
            _fetchingGeneralForId.value = null
        }
    }

    fun deleteWord(entry: VocabEntity) {
        viewModelScope.launch {
            vocabRepository.deleteById(entry.id)
            backupManager.scheduleAutoBackup()
            _lastDeleted.value = entry
            _statusMessage.value = "Removed \"${entry.word}\""
        }
    }

    fun undoDelete() {
        val entry = _lastDeleted.value ?: return
        _lastDeleted.value = null
        viewModelScope.launch {
            vocabRepository.restoreVocab(entry)
            backupManager.scheduleAutoBackup()
            _statusMessage.value = "Restored \"${entry.word}\""
        }
    }

    fun clearStatus() {
        _statusMessage.value = null
        _lastDeleted.value = null
    }

    fun exportToUri(context: Context, uri: Uri, format: ExportFormat) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val items = vocabRepository.getAllOnce()
                    val content = when (format) {
                        ExportFormat.CSV -> VocabExporter.toCsv(items)
                        ExportFormat.JSON -> VocabExporter.toJson(items)
                        ExportFormat.ANKI -> VocabExporter.toAnkiTsv(items)
                    }
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    } ?: error("Could not write to selected file.")
                    items.size
                }
            }
            result.onSuccess { count ->
                _statusMessage.value = "Exported $count words as ${format.label}"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Export failed."
            }
        }
    }

    class Factory(
        private val vocabRepository: VocabRepository,
        private val backupManager: BackupFolderManager,
        private val preferences: PreferencesManager,
        private val groqClient: GroqApiClient
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VocabViewModel(vocabRepository, backupManager, preferences, groqClient) as T
        }
    }
}
