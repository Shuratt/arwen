package com.arwen.app.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arwen.core.database.dao.BookDao
import com.arwen.core.database.dao.ReadingProgressDao
import com.arwen.core.database.entity.BookEntity
import com.arwen.core.database.entity.ReadingProgressEntity
import com.arwen.core.ebook.EbookRepository
import com.arwen.core.player.AudiobookPlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryBookItem(
    val book: BookEntity,
    val progress: ReadingProgressEntity?,
    val isLastOpened: Boolean,
) {
    val progressPercent: Int
        get() = ((progress?.totalProgression ?: 0.0) * 100.0).toInt().coerceIn(0, 100)
}

data class LibraryUiState(
    val books: List<LibraryBookItem> = emptyList(),
    val isImporting: Boolean = false,
    val importError: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val bookDao: BookDao,
    private val readingProgressDao: ReadingProgressDao,
    private val ebookRepository: EbookRepository,
    private val playerController: AudiobookPlayerController,
) : ViewModel() {

    private val isImporting = MutableStateFlow(false)
    private val importError = MutableStateFlow<String?>(null)

    val uiState: StateFlow<LibraryUiState> = combine(
        bookDao.observeAllBooks(),
        readingProgressDao.observeAllProgress(),
        bookDao.observeLastOpenedBook(),
        isImporting,
        importError,
    ) { books, progressList, lastOpened, importing, error ->
        val progressByBook = progressList.associateBy { it.bookId }
        val items = books.map { book ->
            LibraryBookItem(
                book = book,
                progress = progressByBook[book.id],
                isLastOpened = lastOpened?.id == book.id,
            )
        }
        LibraryUiState(
            books = items,
            isImporting = importing,
            importError = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    fun importBook(uri: Uri, onImported: (String) -> Unit) {
        viewModelScope.launch {
            isImporting.value = true
            importError.value = null
            ebookRepository.importEbook(uri).fold(
                onSuccess = { imported ->
                    isImporting.value = false
                    onImported(imported.bookId)
                },
                onFailure = { error ->
                    isImporting.value = false
                    importError.value = error.message ?: "Errore durante l'importazione dell'ebook"
                },
            )
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            val coverPath = bookDao.getBookById(bookId)?.coverPath
            playerController.onBookDeleted(bookId, coverPath)
            bookDao.deleteById(bookId)
        }
    }

    fun dismissError() {
        importError.value = null
    }
}
