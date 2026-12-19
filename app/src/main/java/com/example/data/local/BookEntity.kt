package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String = "",
    val format: String, // "EPUB", "MD", "PDF"
    val filePath: String,
    val sourceUri: String = "",
    val fileSizeBytes: Long = 0L,
    val chapterCount: Int = 1,
    val lastChapterIndex: Int = 0,
    val lastPageIndex: Int = 0,
    val lastScrollOffset: Int = 0,
    val progressPercent: Int = 0,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val addedAt: Long = System.currentTimeMillis()
)
