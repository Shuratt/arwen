package com.arwen.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.arwen.core.database.entity.BookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY COALESCE(lastOpenedAtEpochMs, addedAtEpochMs) DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: String): BookEntity?

    @Query("SELECT * FROM books WHERE safUri = :safUri LIMIT 1")
    suspend fun getBookBySafUri(safUri: String): BookEntity?

    @Query("SELECT * FROM books WHERE lastOpenedAtEpochMs IS NOT NULL ORDER BY lastOpenedAtEpochMs DESC LIMIT 1")
    fun observeLastOpenedBook(): Flow<BookEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity)

    @Query("UPDATE books SET lastOpenedAtEpochMs = :timestampMs WHERE id = :bookId")
    suspend fun updateLastOpened(bookId: String, timestampMs: Long)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteById(bookId: String)
}
