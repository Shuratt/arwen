package com.arwen.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.arwen.core.database.dao.BookDao
import com.arwen.core.database.dao.BookmarkDao
import com.arwen.core.database.dao.ReadingProgressDao
import com.arwen.core.database.entity.BookEntity
import com.arwen.core.database.entity.BookmarkEntity
import com.arwen.core.database.entity.ReadingProgressEntity

@Database(
    entities = [
        BookEntity::class,
        ReadingProgressEntity::class,
        BookmarkEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun bookmarkDao(): BookmarkDao
}
