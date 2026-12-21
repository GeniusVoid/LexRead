package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "line_notes",
    indices = [Index(value = ["bookId", "chapterIndex", "blockIndex"], unique = false)]
)
data class LineNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val bookTitle: String,
    val chapterIndex: Int,
    val blockIndex: Int,
    val lineSnippet: String,
    val noteText: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
