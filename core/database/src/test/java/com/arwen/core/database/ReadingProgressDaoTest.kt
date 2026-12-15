package com.arwen.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arwen.core.database.dao.BookDao
import com.arwen.core.database.dao.ReadingProgressDao
import com.arwen.core.database.entity.BookEntity
import com.arwen.core.database.entity.ReadingProgressEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadingProgressDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var bookDao: BookDao
    private lateinit var progressDao: ReadingProgressDao

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        bookDao = db.bookDao()
        progressDao = db.readingProgressDao()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `upsert saves and updates reading progress with locator and progression`() = runTest {
        val book = BookEntity(
            id = "book_1",
            title = "I Promessi Sposi",
            author = "Alessandro Manzoni",
            format = "EPUB",
            safUri = "content://books/promessi_sposi.epub",
            coverPath = null,
            chapterCount = 38,
            addedAtEpochMs = 1_000L,
            lastOpenedAtEpochMs = 2_000L,
        )
        bookDao.upsert(book)

        val initial = ReadingProgressEntity(
            bookId = "book_1",
            locatorJson = """{"href":"chapter1.xhtml"}""",
            chapterHref = "chapter1.xhtml",
            chapterTitle = "Capitolo I",
            sentenceIndex = 4,
            audioPositionMs = 1_500L,
            totalProgression = 0.05,
            updatedAtEpochMs = 3_000L,
        )
        progressDao.upsert(initial)

        val loaded = progressDao.getProgress("book_1")
        assertThat(loaded).isEqualTo(initial)

        val updated = initial.copy(
            chapterHref = "chapter2.xhtml",
            chapterTitle = "Capitolo II",
            sentenceIndex = 12,
            audioPositionMs = 4_200L,
            totalProgression = 0.12,
            updatedAtEpochMs = 8_000L,
        )
        progressDao.upsert(updated)

        val observed = progressDao.observeProgress("book_1").first()
        assertThat(observed).isEqualTo(updated)
    }

    @Test
    fun `deleting book cascades to reading progress`() = runTest {
        bookDao.upsert(
            BookEntity(
                id = "book_2",
                title = "La Divina Commedia",
                author = "Dante Alighieri",
                format = "PDF",
                safUri = "content://books/commedia.pdf",
                coverPath = null,
                chapterCount = 100,
                addedAtEpochMs = 1_000L,
                lastOpenedAtEpochMs = null,
            ),
        )
        progressDao.upsert(
            ReadingProgressEntity(
                bookId = "book_2",
                locatorJson = """{"href":"page1.pdf"}""",
                chapterHref = "page1.pdf",
                chapterTitle = "Inferno I",
                sentenceIndex = 0,
                audioPositionMs = 0L,
                totalProgression = 0.01,
                updatedAtEpochMs = 2_000L,
            ),
        )

        bookDao.deleteById("book_2")
        assertThat(progressDao.getProgress("book_2")).isNull()
    }
}
