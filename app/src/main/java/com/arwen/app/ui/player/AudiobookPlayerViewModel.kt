package com.arwen.app.ui.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arwen.core.database.dao.BookmarkDao
import com.arwen.core.database.entity.BookmarkEntity
import com.arwen.core.database.preferences.ReaderTheme
import com.arwen.core.player.AudiobookPlayerController
import com.arwen.core.player.AudiobookPlayerState
import com.arwen.core.player.SleepTimerOption
import com.arwen.core.tts.ItalianVoice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AudiobookPlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playerController: AudiobookPlayerController,
    private val bookmarkDao: BookmarkDao,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    val playerState: StateFlow<AudiobookPlayerState> = playerController.state

    val bookmarks: StateFlow<List<BookmarkEntity>> = bookmarkDao
        .observeBookmarksForBook(bookId)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    init {
        viewModelScope.launch {
            playerController.openBook(bookId)
        }
    }

    fun togglePlayPause() = playerController.togglePlayPause()

    fun seekBackward15s() = playerController.seekBackward15s()

    fun seekForward30s() = playerController.seekForward30s()

    fun previousChapter() = playerController.previousChapter()

    fun nextChapter() = playerController.nextChapter()

    fun selectChapter(chapterIndex: Int) = playerController.selectChapter(chapterIndex, autoPlay = true)

    fun playSentence(sentenceIndex: Int) = playerController.playSentence(sentenceIndex)

    fun setVoice(voice: ItalianVoice) = playerController.setVoice(voice)

    fun toggleDualVoice() = playerController.toggleDualVoice()

    fun setSpeechRate(rate: Float) = playerController.setSpeechRate(rate)

    fun toggleAutoScroll() = playerController.toggleAutoScroll()

    fun setReaderTheme(theme: ReaderTheme) = playerController.setReaderTheme(theme)

    fun setReaderFontSizeSp(sizeSp: Float) = playerController.setReaderFontSizeSp(sizeSp)

    fun setReaderLineHeightMultiplier(multiplier: Float) =
        playerController.setReaderLineHeightMultiplier(multiplier)

    fun toggleReaderSerifFont() = playerController.toggleReaderSerifFont()

    fun setSleepTimer(option: SleepTimerOption) = playerController.setSleepTimer(option)

    fun pregenerateCurrentChapter() = playerController.pregenerateCurrentChapter()

    fun cancelPregeneration() = playerController.cancelPregeneration()

    fun exportCurrentChapterToM4a() = playerController.exportCurrentChapterToM4a()

    fun dismissActionMessage() = playerController.dismissActionMessage()

    fun dismissErrorMessage() = playerController.dismissErrorMessage()

    fun addBookmark(note: String = "") {
        viewModelScope.launch {
            playerController.addBookmark(note)
        }
    }

    fun jumpToBookmark(bookmark: BookmarkEntity) = playerController.jumpToBookmark(bookmark)

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            bookmarkDao.deleteById(bookmarkId)
        }
    }
}
