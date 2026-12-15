package com.arwen.core.ebook

data class ChapterNode(
    val id: String,
    val title: String,
    val href: String,
    val depth: Int,
    val orderIndex: Int,
    val children: List<ChapterNode> = emptyList(),
)

data class ExtractedBlock(
    val index: Int,
    val rawText: String,
    val normalizedText: String,
    val isHeading: Boolean,
    val isDialogue: Boolean = false,
    val locatorJson: String,
)

data class ImportedBookResult(
    val bookId: String,
    val title: String,
    val author: String,
    val format: String,
    val chapterCount: Int,
)
