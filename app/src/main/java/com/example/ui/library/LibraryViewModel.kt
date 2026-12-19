package com.example.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.BookEntity
import com.example.data.repository.BookRepository
import com.example.data.repository.VocabRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val vocabCount: Int = 0,
    val isImporting: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

class LibraryViewModel(
    private val bookRepository: BookRepository,
    vocabRepository: VocabRepository
) : ViewModel() {

    private val _isImporting = MutableStateFlow(false)
    private val _status = MutableStateFlow<Pair<String, Boolean>?>(null)

    val uiState: StateFlow<LibraryUiState> = combine(
        bookRepository.allBooks,
        vocabRepository.allVocab,
        _isImporting,
        _status
    ) { books, vocab, importing, status ->
        LibraryUiState(
            books = books,
            vocabCount = vocab.size,
            isImporting = importing,
            statusMessage = status?.first,
            isError = status?.second ?: false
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
                _status.value = "Added \"${book.title}\" (${book.format})" to false
                onImported(book)
            }.onFailure { err ->
                _status.value = (err.localizedMessage ?: "Failed to import file.") to true
            }
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch {
            bookRepository.deleteBook(book)
            _status.value = "Removed \"${book.title}\". Saved vocabulary was kept." to false
        }
    }

    fun clearStatus() {
        _status.value = null
    }

    class Factory(
        private val bookRepository: BookRepository,
        private val vocabRepository: VocabRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(bookRepository, vocabRepository) as T
        }
    }
}
