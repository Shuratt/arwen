package com.arwen.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.arwen.core.database.dao.BookDao
import com.arwen.core.ebook.EbookRepository
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import javax.inject.Inject

/**
 * Servizio Media3 (`MediaLibraryService`) per la riproduzione continua dell'audiolibro a schermo spento,
 * controlli su Lock Screen, cuffie Bluetooth e navigazione libreria/capitoli su Android Auto.
 */
@AndroidEntryPoint
class AudiobookPlaybackService : MediaLibraryService() {

    @Inject
    lateinit var bookDao: BookDao

    @Inject
    lateinit var ebookRepository: EbookRepository

    @Inject
    lateinit var autoBrowseRequestBus: AutoBrowseRequestBus

    @Inject
    lateinit var playerController: AudiobookPlayerController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var mediaLibrarySession: MediaLibrarySession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val sessionActivity = launchIntent?.let { intent ->
            intent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        mediaLibrarySession = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .apply {
                if (sessionActivity != null) {
                    setSessionActivity(sessionActivity)
                }
            }
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession?.player
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaLibrarySession?.run {
            player.release()
            release()
            mediaLibrarySession = null
        }
        super.onDestroy()
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Arwen Libreria")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS)
                        .build(),
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            when {
                parentId == ROOT_ID -> {
                    val books = bookDao.observeAllBooks().first()
                    val items = books.map { book ->
                        MediaItem.Builder()
                            .setMediaId("$BOOK_PREFIX${book.id}")
                            .setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle(book.title)
                                    .setArtist(book.author)
                                    .setIsBrowsable(true)
                                    .setIsPlayable(false)
                                    .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                                    .build(),
                            )
                            .build()
                    }
                    LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                }

                parentId.startsWith(BOOK_PREFIX) -> {
                    val bookId = parentId.removePrefix(BOOK_PREFIX)
                    val book = bookDao.getBookById(bookId)
                    if (book == null) {
                        LibraryResult.ofItemList(ImmutableList.of(), params)
                    } else {
                        val chapters = ebookRepository.loadChapterTree(book.safUri)
                            .map { ebookRepository.flattenChapters(it) }
                            .getOrDefault(emptyList())
                        val items = chapters.mapIndexed { idx, ch ->
                            MediaItem.Builder()
                                .setMediaId("$CHAPTER_PREFIX$bookId:$idx")
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(ch.title)
                                        .setArtist(book.title)
                                        .setIsBrowsable(false)
                                        .setIsPlayable(true)
                                        .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER)
                                        .build(),
                                )
                                .build()
                        }
                        LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                    }
                }

                else -> LibraryResult.ofItemList(ImmutableList.of(), params)
            }
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val target = mediaItems.getOrNull(startIndex) ?: mediaItems.firstOrNull()
            val id = target?.mediaId.orEmpty()
            if (id.startsWith(CHAPTER_PREFIX)) {
                val payload = id.removePrefix(CHAPTER_PREFIX)
                val parts = payload.split(':')
                val bookId = parts.getOrNull(0)
                val chapterIdx = parts.getOrNull(1)?.toIntOrNull() ?: 0
                if (!bookId.isNullOrBlank()) {
                    autoBrowseRequestBus.emit(bookId, chapterIdx)
                }
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L),
                )
            }
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }
    }

    companion object {
        private const val ROOT_ID = "arwen_root"
        private const val BOOK_PREFIX = "book:"
        private const val CHAPTER_PREFIX = "chapter:"
    }
}
