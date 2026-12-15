package com.arwen.core.player

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

data class AutoPlaybackRequest(
    val bookId: String,
    val chapterIndex: Int,
)

@Singleton
class AutoBrowseRequestBus @Inject constructor() {
    private val _requests = MutableSharedFlow<AutoPlaybackRequest>(extraBufferCapacity = 4)
    val requests = _requests.asSharedFlow()

    fun emit(bookId: String, chapterIndex: Int) {
        _requests.tryEmit(AutoPlaybackRequest(bookId, chapterIndex))
    }
}
