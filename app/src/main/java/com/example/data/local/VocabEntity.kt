package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "vocabulary",
    indices = [Index(value = ["normalizedWord"], unique = false)]
)
data class VocabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val normalizedWord: String,
    val partOfSpeech: String,
    val englishMeaning: String, // Contextual meaning (backward compatible with v1)
    val generalMeaning: String = "", // Standalone dictionary meaning
    val hindiMeaning: String = "",
    val contextNote: String = "",
    val sourceSentence: String,
    val bookTitle: String,
    val createdAt: Long = System.currentTimeMillis(),
    val masteryLevel: Int = 0 // 0 = Still Learning, 1 = Mastered
)
