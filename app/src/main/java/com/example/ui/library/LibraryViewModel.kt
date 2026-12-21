package com.example.ui.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupFolderManager
import com.example.data.local.BackupSettings
import com.example.data.local.BookEntity
import com.example.data.local.PreferencesManager
import com.example.data.repository.BookRepository
import com.example.data.repository.VocabRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val vocabCount: Int = 0,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false,
    val backupSettings: BackupSettings = BackupSettings()
)

class LibraryViewModel(
    private val bookRepository: BookRepository,
    vocabRepository: VocabRepository,
    private val preferences: PreferencesManager,
    private val backupManager: BackupFolderManager
) : ViewModel() {

    private val _isImporting = MutableStateFlow(false)
    private val _status = MutableStateFlow<Pair<String, Boolean>?>(null)

    val uiState: StateFlow<LibraryUiState> = combine(
        bookRepository.allBooks,
        vocabRepository.allVocab,
        _isImporting,
        _status,
        preferences.backupSettings
    ) { books, vocab, importing, status, backup ->
        LibraryUiState(
            books = books,
            vocabCount = vocab.size,
            isImporting = importing,
            statusMessage = status?.first,
            isError = status?.second ?: false,
            backupSettings = backup
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            bookRepository.ensureSampleBookSeeded()
        }
    }

    fun importBook(uri: Uri, onImported: (BookEntity) -> Unit = {}) {
        viewModelScope.launch {
            _isImporting.value = true
            _status.value = null
            val result = bookRepository.importDocument(uri)
            _isImporting.value = false
            result.onSuccess { book ->
                backupManager.scheduleAutoBackup()
                _status.value = "Added \"${book.title}\" (${book.format})" to false
                onImported(book)
            }.onFailure { err ->
                _status.value = (err.localizedMessage ?: "Failed to import file.") to true
            }
        }
    }

    fun importMultipleBooks(uris: List<Uri>, onSingleImported: (BookEntity) -> Unit = {}) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            importBook(uris.first(), onSingleImported)
            return
        }
        viewModelScope.launch {
            _isImporting.value = true
            var ok = 0
            var fail = 0
            uris.forEach { uri ->
                val res = bookRepository.importDocument(uri)
                if (res.isSuccess) ok++ else fail++
            }
            _isImporting.value = false
            if (ok > 0) backupManager.scheduleAutoBackup()
            _status.value = if (fail == 0) {
                "Imported $ok books into your library" to false
            } else {
                "Imported $ok books ($fail skipped)" to (ok == 0)
            }
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch {
            bookRepository.deleteBook(book)
            backupManager.scheduleAutoBackup()
            _status.value = "Removed \"${book.title}\". Saved vocabulary was kept." to false
        }
    }

    fun dismissBackupPrompt() {
        viewModelScope.launch {
            preferences.setBackupPromptShown(true)
        }
    }

    fun onBackupFolderSelected(context: Context, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            preferences.setBackupFolderUri(uri.toString())
            _isImporting.value = true
            if (backupManager.hasExistingBackup(uri)) {
                backupManager.restoreAll(uri).onSuccess { s ->
                    _status.value = "Auto-restored ${s.booksRestored} books, ${s.vocabRestored} words & ${s.notesRestored} notes!" to false
                }.onFailure { err ->
                    _status.value = (err.localizedMessage ?: "Could not auto-restore backup.") to true
                }
            } else {
                backupManager.backupAll(uri).onSuccess { s ->
                    _status.value = "Backup folder linked (${s.booksCount} books backed up)." to false
                }.onFailure { err ->
                    _status.value = (err.localizedMessage ?: "Initial backup failed.") to true
                }
            }
            _isImporting.value = false
        }
    }

    fun clearStatus() {
        _status.value = null
    }

    class Factory(
        private val bookRepository: BookRepository,
        private val vocabRepository: VocabRepository,
        private val preferences: PreferencesManager,
        private val backupManager: BackupFolderManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(bookRepository, vocabRepository, preferences, backupManager) as T
        }
    }
}
