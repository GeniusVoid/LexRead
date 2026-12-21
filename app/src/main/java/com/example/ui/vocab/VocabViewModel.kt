package com.example.ui.vocab

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupFolderManager
import com.example.data.local.VocabEntity
import com.example.data.repository.VocabRepository
import com.example.reader.VocabExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PracticeMode {
    NONE,
    FLASHCARDS,
    FILL_BLANK,
    AI_COACH
}

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    CSV("csv", "text/csv", "CSV Spreadsheet"),
    JSON("json", "application/json", "JSON Backup"),
    ANKI("txt", "text/plain", "Anki Import (.txt)")
}

data class VocabUiState(
    val allItems: List<VocabEntity> = emptyList(),
    val filteredItems: List<VocabEntity> = emptyList(),
    val bookTitles: List<String> = emptyList(),
    val selectedBook: String? = null,
    val searchQuery: String = "",
    val masteredCount: Int = 0,
    val learningCount: Int = 0,
    val practiceMode: PracticeMode = PracticeMode.NONE,
    val statusMessage: String? = null,
    val lastDeleted: VocabEntity? = null
)

class VocabViewModel(
    private val vocabRepository: VocabRepository,
    private val backupManager: BackupFolderManager
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedBook = MutableStateFlow<String?>(null)
    private val _practiceMode = MutableStateFlow(PracticeMode.NONE)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _lastDeleted = MutableStateFlow<VocabEntity?>(null)

    val uiState: StateFlow<VocabUiState> = combine(
        vocabRepository.allVocab,
        vocabRepository.distinctBookTitles,
        _searchQuery,
        _selectedBook,
        combine(_practiceMode, _statusMessage, _lastDeleted) { mode, msg, deleted ->
            Triple(mode, msg, deleted)
        }
    ) { items, titles, query, selectedBook, extra ->
        val q = query.trim().lowercase()
        val filtered = items.filter { entry ->
            val matchesBook = selectedBook == null || entry.bookTitle == selectedBook
            val matchesQuery = q.isEmpty() ||
                entry.word.lowercase().contains(q) ||
                entry.englishMeaning.lowercase().contains(q) ||
                entry.generalMeaning.lowercase().contains(q) ||
                entry.hindiMeaning.lowercase().contains(q) ||
                entry.sourceSentence.lowercase().contains(q)
            matchesBook && matchesQuery
        }
        val mastered = items.count { it.masteryLevel >= 1 }
        VocabUiState(
            allItems = items,
            filteredItems = filtered,
            bookTitles = titles,
            selectedBook = selectedBook?.takeIf { it in titles },
            searchQuery = query,
            masteredCount = mastered,
            learningCount = items.size - mastered,
            practiceMode = extra.first,
            statusMessage = extra.second,
            lastDeleted = extra.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VocabUiState()
    )

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectBookFilter(bookTitle: String?) {
        _selectedBook.value = bookTitle
    }

    fun startPractice(mode: PracticeMode) {
        _practiceMode.value = mode
    }

    fun exitPractice() {
        _practiceMode.value = PracticeMode.NONE
    }

    fun setMastery(id: Long, masteryLevel: Int) {
        viewModelScope.launch {
            vocabRepository.setMastery(id, masteryLevel)
            backupManager.scheduleAutoBackup()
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
        private val backupManager: BackupFolderManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VocabViewModel(vocabRepository, backupManager) as T
        }
    }
}
