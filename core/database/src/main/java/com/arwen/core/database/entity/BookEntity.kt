package com.arwen.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val format: String, // "EPUB" o "PDF"
    val safUri: String,
    val coverPath: String?,
    val chapterCount: Int,
    val addedAtEpochMs: Long,
    val lastOpenedAtEpochMs: Long?,
)
